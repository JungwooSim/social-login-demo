package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.DatePolicy
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Ids
import com.example.sociallogin.domain.AppleToken
import com.example.sociallogin.domain.Device
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.Provider
import com.example.sociallogin.domain.SocialAccount
import com.example.sociallogin.domain.User
import com.example.sociallogin.domain.UserStatus
import com.example.sociallogin.dto.AppleTicketPayload
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.dto.LoginResult
import com.example.sociallogin.dto.RestorePayload
import com.example.sociallogin.dto.UserResponse
import com.example.sociallogin.event.AuthEventPublisher
import com.example.sociallogin.repository.SocialAccountRepository
import com.example.sociallogin.repository.UserRepository
import com.example.sociallogin.repository.WithdrawalRecordRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Base64

/** 소셜 서비스가 확인해 준 사람 정보 */
data class SocialIdentity(
    val provider: Provider,
    val sub: String,
    val email: String?,
    val isPrivateEmail: Boolean,
    val name: String?,
    val picture: String?,
    val appleToken: AppleToken? = null,
)

/**
 * 회원 찾기와 판단 (TRD 9장 그림):
 * 소셜 계정이 있나 → (정상 회원 → 로그인 / 탈퇴 대기 → 탈퇴 취소 물음)
 * 없으면 → 60일 제한 확인 → 바로 가입. 같은 이메일 회원이 있는지는 보지 않는다.
 */
@Service
@Transactional
class MemberService(
    private val userRepository: UserRepository,
    private val socialAccountRepository: SocialAccountRepository,
    private val withdrawalRecordRepository: WithdrawalRecordRepository,
    private val sessionService: SessionService,
    private val store: OneTimeTokenStore,
    private val cipher: SecretCipher,
    private val datePolicy: DatePolicy,
    private val events: AuthEventPublisher,
) {

    fun loginOrSignup(identity: SocialIdentity, device: Device): LoginResponse {
        val account = socialAccountRepository.findByProviderAndProviderSub(identity.provider, identity.sub)
        if (account != null) return loginExisting(account, device, identity.appleToken, newUser = false)

        ensureRejoinAllowed(identity)
        val (user, created) = signup(identity)
        val tokens = sessionService.start(user, device)
        events.loginHistory(LoginEvent.SIGNUP, user.id, created.provider, device.type, tokens.sessionId)
        return loggedIn(tokens, user, created, newUser = true)
    }

    /**
     * Android Apple 로그인 콜백: 처음이면 여기서 바로 가입시키고, 앱에 넘길 티켓 내용을 만든다.
     * 세션은 앱이 티켓을 보낼 때 만든다.
     */
    fun prepareAppleTicket(identity: SocialIdentity): AppleTicketPayload {
        val account = socialAccountRepository.findByProviderAndProviderSub(identity.provider, identity.sub)
        if (account == null) {
            ensureRejoinAllowed(identity)
            val (user, created) = signup(identity)
            events.loginHistory(LoginEvent.SIGNUP, user.id, created.provider)
            return AppleTicketPayload(created.id, newUser = true)
        }
        val user = userRepository.findById(account.userId).orElseThrow()
        if (user.status == UserStatus.ACTIVE) {
            identity.appleToken?.let(account::updateAppleToken)
            return AppleTicketPayload(account.id, newUser = false)
        }
        ensureRestorable(user)
        return AppleTicketPayload(
            account.id,
            newUser = false,
            appleRefreshTokenEnc = identity.appleToken?.encrypted?.let(Base64.getEncoder()::encodeToString),
            appleClientId = identity.appleToken?.clientId,
        )
    }

    fun loginWithAppleTicket(ticket: AppleTicketPayload, device: Device): LoginResponse {
        val account = socialAccountRepository.findById(ticket.socialAccountId)
            .orElseThrow { ApiException(ErrorCode.APPLE_TICKET_INVALID) }
        return loginExisting(account, device, ticket.appleToken(), ticket.newUser)
    }

    /** 탈퇴 취소 (TRD 9장) */
    fun restore(payload: RestorePayload, device: Device): LoginResponse {
        val user = userRepository.findByIdForUpdate(payload.userId) ?: throw ApiException(ErrorCode.RESTORE_PERIOD_OVER)
        if (user.status != UserStatus.PENDING_DELETION) throw ApiException(ErrorCode.RESTORE_TOKEN_INVALID)
        if (!datePolicy.now().isBefore(datePolicy.deleteScheduledAt(user.withdrawnAt!!))) {
            throw ApiException(ErrorCode.RESTORE_PERIOD_OVER)
        }
        user.restore()

        val account = socialAccountRepository.findByUserId(user.id)!!
        // 탈퇴 기록은 회원 번호와 연결되어 있지 않으므로 HMAC 값을 다시 계산해 찾아 지운다.
        withdrawalRecordRepository.deleteByProviderAndHmac(account.provider, cipher.withdrawalHmac(account.provider, account.providerSub))
        // Apple 연결은 탈퇴 때 끊었으므로, 이번 로그인에서 받은 새 토큰을 저장한다.
        payload.appleToken()?.let(account::updateAppleToken)

        val tokens = sessionService.start(user, device)
        events.loginHistory(LoginEvent.RESTORE, user.id, account.provider, device.type, tokens.sessionId)
        return loggedIn(tokens, user, account, newUser = false)
    }

    private fun loginExisting(account: SocialAccount, device: Device, appleToken: AppleToken?, newUser: Boolean): LoginResponse {
        val user = userRepository.findById(account.userId).orElseThrow()
        return when (user.status) {
            UserStatus.ACTIVE -> {
                appleToken?.let(account::updateAppleToken)
                val tokens = sessionService.start(user, device)
                events.loginHistory(LoginEvent.LOGIN, user.id, account.provider, device.type, tokens.sessionId)
                loggedIn(tokens, user, account, newUser)
            }
            UserStatus.PENDING_DELETION -> {
                val deleteScheduledAt = ensureRestorable(user)
                val restoreToken = store.issueRestoreToken(
                    RestorePayload(
                        user.id,
                        appleRefreshTokenEnc = appleToken?.encrypted?.let(Base64.getEncoder()::encodeToString),
                        appleClientId = appleToken?.clientId,
                    ),
                )
                LoginResponse(
                    result = LoginResult.RESTORE_AVAILABLE,
                    restoreToken = restoreToken,
                    deleteScheduledAt = datePolicy.toKst(deleteScheduledAt),
                )
            }
        }
    }

    /**
     * 탈퇴 후 30일이 지났는데 정리 작업(04시)이 아직 돌지 않았으면,
     * 이미 파기된 것처럼 다시 가입 제한으로 답한다.
     */
    private fun ensureRestorable(user: User): java.time.Instant {
        val withdrawnAt = user.withdrawnAt!!
        val deleteScheduledAt = datePolicy.deleteScheduledAt(withdrawnAt)
        if (!datePolicy.now().isBefore(deleteScheduledAt)) {
            throw datePolicy.rejoinRestricted(datePolicy.rejoinAvailableAt(withdrawnAt))
        }
        return deleteScheduledAt
    }

    private fun ensureRejoinAllowed(identity: SocialIdentity) {
        val record = withdrawalRecordRepository
            .findFirstByProviderAndProviderSubHmacAndRejoinAvailableAtAfterOrderByRejoinAvailableAtDesc(
                identity.provider,
                cipher.withdrawalHmac(identity.provider, identity.sub),
                datePolicy.now(),
            )
        if (record != null) throw datePolicy.rejoinRestricted(record.rejoinAvailableAt)
    }

    private fun signup(identity: SocialIdentity): Pair<User, SocialAccount> {
        val now = datePolicy.now()
        val user = userRepository.save(User(identity.name, identity.email, identity.picture, now))
        val account = socialAccountRepository.save(
            SocialAccount(
                userId = user.id,
                provider = identity.provider,
                providerSub = identity.sub,
                email = identity.email,
                isPrivateEmail = identity.isPrivateEmail,
                appleRefreshTokenEnc = identity.appleToken?.encrypted,
                appleClientId = identity.appleToken?.clientId,
                createdAt = now,
            ),
        )
        return user to account
    }

    private fun loggedIn(tokens: IssuedTokens, user: User, account: SocialAccount, newUser: Boolean) = LoginResponse(
        result = LoginResult.LOGGED_IN,
        accessToken = tokens.accessToken,
        refreshToken = tokens.refreshToken,
        expiresIn = tokens.expiresIn,
        newUser = newUser,
        user = UserResponse(Ids.user(user.id), user.name, user.email, user.profileImageUrl, account.provider),
    )

    private fun AppleTicketPayload.appleToken() = toAppleToken(appleRefreshTokenEnc, appleClientId)
    private fun RestorePayload.appleToken() = toAppleToken(appleRefreshTokenEnc, appleClientId)
    private fun toAppleToken(enc: String?, clientId: String?) =
        if (enc != null && clientId != null) AppleToken(Base64.getDecoder().decode(enc), clientId) else null
}
