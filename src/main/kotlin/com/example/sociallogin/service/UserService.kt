package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.AuthPrincipal
import com.example.sociallogin.common.DatePolicy
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Ids
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.UserStatus
import com.example.sociallogin.domain.WithdrawalRecord
import com.example.sociallogin.dto.AppleRevokeMessage
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.dto.MeResponse
import com.example.sociallogin.dto.RestoreRequest
import com.example.sociallogin.dto.SessionResponse
import com.example.sociallogin.dto.WithdrawResponse
import com.example.sociallogin.event.AuthEventPublisher
import com.example.sociallogin.repository.SocialAccountRepository
import com.example.sociallogin.repository.UserRepository
import com.example.sociallogin.repository.WithdrawalRecordRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Base64

@Service
class UserService(
    private val userRepository: UserRepository,
    private val socialAccountRepository: SocialAccountRepository,
    private val withdrawalRecordRepository: WithdrawalRecordRepository,
    private val sessionService: SessionService,
    private val memberService: MemberService,
    private val store: OneTimeTokenStore,
    private val cipher: SecretCipher,
    private val datePolicy: DatePolicy,
    private val events: AuthEventPublisher,
) {

    @Transactional(readOnly = true)
    fun me(principal: AuthPrincipal): MeResponse {
        val user = userRepository.findById(principal.userId).orElseThrow { ApiException(ErrorCode.SESSION_ENDED) }
        val account = socialAccountRepository.findByUserId(user.id)!!
        val sessions = sessionService.activeSessions(user.id).map {
            SessionResponse(it.deviceType, it.deviceModel, datePolicy.toKst(it.lastUsedAt), it.id == principal.sessionId)
        }
        return MeResponse(Ids.user(user.id), user.name, user.email, user.profileImageUrl, account.provider, sessions)
    }

    /**
     * 탈퇴 (TRD 9장). 한 트랜잭션 안에서 탈퇴 대기로 바꾸고, 모든 기기를 로그아웃하고, 탈퇴 기록을 남긴다.
     * Apple 연결 끊기는 커밋 뒤 Kafka 로 보낸다.
     */
    @Transactional
    fun withdraw(principal: AuthPrincipal): WithdrawResponse {
        val user = userRepository.findByIdForUpdate(principal.userId) ?: throw ApiException(ErrorCode.SESSION_ENDED)
        if (user.status != UserStatus.ACTIVE) throw ApiException(ErrorCode.SESSION_ENDED)
        val now = datePolicy.now()

        user.withdraw(now)
        sessionService.revokeAll(user.id)

        val account = socialAccountRepository.findByUserId(user.id)!!
        val rejoinAvailableAt = datePolicy.rejoinAvailableAt(now)
        withdrawalRecordRepository.save(
            WithdrawalRecord(account.provider, cipher.withdrawalHmac(account.provider, account.providerSub), now, rejoinAvailableAt),
        )
        events.loginHistory(LoginEvent.WITHDRAW, user.id, account.provider, principal.deviceType, principal.sessionId)

        val appleToken = account.appleRefreshTokenEnc
        val appleClientId = account.appleClientId
        if (appleToken != null && appleClientId != null) {
            events.appleRevoke(
                AppleRevokeMessage(user.id, account.id, Base64.getEncoder().encodeToString(appleToken), appleClientId),
            )
        }
        return WithdrawResponse(datePolicy.toKst(datePolicy.deleteScheduledAt(now)), datePolicy.toKst(rejoinAvailableAt))
    }

    fun restore(request: RestoreRequest): LoginResponse {
        val payload = store.consumeRestoreToken(request.restoreToken!!) ?: throw ApiException(ErrorCode.RESTORE_TOKEN_INVALID)
        return memberService.restore(payload, request.device!!.toDevice())
    }
}
