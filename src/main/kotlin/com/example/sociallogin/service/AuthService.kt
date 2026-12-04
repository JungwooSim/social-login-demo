package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.AppleToken
import com.example.sociallogin.domain.NoncePurpose
import com.example.sociallogin.domain.Provider
import com.example.sociallogin.dto.AppleUser
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.dto.NonceResponse
import com.example.sociallogin.dto.SocialLoginRequest
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.util.UriComponentsBuilder

/**
 * 소셜 로그인 흐름 (TRD 5장). 외부 서버 호출(ID 토큰 확인, Apple code 교환)은
 * DB 트랜잭션 밖에서 먼저 하고, 회원 처리는 MemberService 트랜잭션에서 한다.
 */
@Service
class AuthService(
    private val props: AppProperties,
    private val store: OneTimeTokenStore,
    private val verifier: IdTokenVerifier,
    private val appleClient: AppleClient,
    private val cipher: SecretCipher,
    private val memberService: MemberService,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun issueNonce(purpose: NoncePurpose): NonceResponse = store.issueNonce(purpose)

    fun login(provider: Provider, request: SocialLoginRequest): LoginResponse {
        val device = request.device!!.toDevice()

        // Android Apple 로그인: 콜백에서 받은 일회용 티켓으로 끝낸다.
        if (provider == Provider.APPLE && !request.appleTicket.isNullOrBlank()) {
            val ticket = store.consumeAppleTicket(request.appleTicket) ?: throw ApiException(ErrorCode.APPLE_TICKET_INVALID)
            return memberService.loginWithAppleTicket(ticket, device)
        }

        val idToken = request.idToken?.takeIf { it.isNotBlank() }
            ?: throw ApiException(ErrorCode.INVALID_REQUEST, "id_token 이 필요해요")
        val nonce = request.nonce?.takeIf { it.isNotBlank() }
            ?: throw ApiException(ErrorCode.INVALID_REQUEST, "nonce 가 필요해요")
        if (!store.consumeNonce(nonce)) throw ApiException(ErrorCode.INVALID_NONCE)

        val identity = when (provider) {
            Provider.GOOGLE, Provider.LINE -> {
                val claims = verifier.verify(provider, idToken, audiences(provider), nonce)
                SocialIdentity(provider, claims.sub, claims.email, false, claims.name, claims.picture)
            }
            Provider.APPLE -> {
                val bundleId = props.apple.bundleId
                val claims = verifier.verify(provider, idToken, setOf(bundleId).filterNot { it.isBlank() }.toSet(), nonce)
                appleIdentity(claims, request.appleUser, request.authorizationCode, bundleId, redirectUri = null)
            }
        }
        return memberService.loginOrSignup(identity, device)
    }

    /**
     * Android Apple 로그인: Apple 이 브라우저를 통해 우리 서버로 결과를 보낸다.
     * 처리 뒤 App Links 주소로 돌려보낼 URL 을 돌려준다 (티켓 또는 오류 코드).
     */
    fun appleCallback(code: String?, idToken: String?, state: String?, userJson: String?, error: String?): String {
        val base = UriComponentsBuilder.fromUriString("https://${props.appLinkHost}/apple-callback")
        return try {
            if (error != null) return base.queryParam("error", "APPLE_$error").build().encode().toUriString()
            if (code.isNullOrBlank() || idToken.isNullOrBlank() || state.isNullOrBlank()) {
                throw ApiException(ErrorCode.INVALID_REQUEST)
            }
            val nonce = store.consumeState(state) ?: throw ApiException(ErrorCode.INVALID_NONCE)
            val serviceId = props.apple.serviceId
            val claims = verifier.verify(Provider.APPLE, idToken, setOf(serviceId).filterNot { it.isBlank() }.toSet(), nonce)
            val appleUser = userJson?.let { runCatching { objectMapper.readValue(it, AppleUser::class.java) }.getOrNull() }
            val identity = appleIdentity(claims, appleUser, code, serviceId, props.apple.redirectUri)

            val ticket = store.issueAppleTicket(memberService.prepareAppleTicket(identity))
            base.queryParam("ticket", ticket).build().encode().toUriString()
        } catch (e: ApiException) {
            log.info("Android Apple 로그인 실패 error_code={}", e.code)
            base.queryParam("error", e.code.name).apply {
                e.details["rejoin_available_at"]?.let { queryParam("rejoin_available_at", it.toString()) }
            }.build().encode().toUriString()
        }
    }

    private fun appleIdentity(
        claims: IdTokenClaims,
        appleUser: AppleUser?,
        authorizationCode: String?,
        clientId: String,
        redirectUri: String?,
    ): SocialIdentity {
        val appleRefreshToken = authorizationCode?.takeIf { it.isNotBlank() }
            ?.let { appleClient.exchangeCode(it, clientId, redirectUri) }
        val email = claims.email ?: appleUser?.email
        return SocialIdentity(
            provider = Provider.APPLE,
            sub = claims.sub,
            email = email,
            isPrivateEmail = email?.endsWith(PRIVATE_RELAY_DOMAIN) == true,
            name = appleUser?.fullName(),
            picture = null,
            appleToken = appleRefreshToken?.let { AppleToken(cipher.encrypt(it), clientId) },
        )
    }

    private fun audiences(provider: Provider): Set<String> = when (provider) {
        Provider.GOOGLE -> props.google.clientIds
        Provider.LINE -> listOf(props.line.channelId)
        Provider.APPLE -> listOf(props.apple.bundleId)
    }.filterNot { it.isBlank() }.toSet()

    companion object {
        const val PRIVATE_RELAY_DOMAIN = "@privaterelay.appleid.com"
    }
}
