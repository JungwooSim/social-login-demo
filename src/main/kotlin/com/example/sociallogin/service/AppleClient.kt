package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.config.AppProperties
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.slf4j.LoggerFactory
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import java.security.KeyFactory
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

/**
 * Apple 서버와 이야기한다: authorization code 교환, 연결 끊기(revoke).
 * client_secret 은 .p8 키로 서버가 직접 만들고 1시간마다 새로 만든다 (TRD 5장, 위험 R9).
 */
@Component
class AppleClient(
    private val props: AppProperties,
    private val restClient: RestClient,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val secrets = ConcurrentHashMap<String, Pair<String, Instant>>()

    private val privateKey: ECPrivateKey by lazy {
        val base64 = props.apple.privateKey
            .replace("\\n", "\n")
            .lines()
            .filterNot { it.startsWith("-----") }
            .joinToString("")
            .trim()
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64))) as ECPrivateKey
    }

    val configured: Boolean get() = props.apple.configured

    data class TokenResponse(val refreshToken: String?)

    /** authorization code 를 Apple 리프레시 토큰으로 바꾼다. Apple 설정이 없으면 건너뛴다(null). */
    fun exchangeCode(code: String, clientId: String, redirectUri: String?): String? {
        if (!configured) {
            log.warn("Apple 설정이 없어 authorization code 교환을 건너뜁니다 (탈퇴 때 Apple 연결 끊기를 할 수 없음)")
            return null
        }
        val form = LinkedMultiValueMap<String, String>().apply {
            add("client_id", clientId)
            add("client_secret", clientSecret(clientId))
            add("code", code)
            add("grant_type", "authorization_code")
            if (!redirectUri.isNullOrBlank()) add("redirect_uri", redirectUri)
        }
        return try {
            restClient.post().uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(TokenResponse::class.java)
                ?.refreshToken
        } catch (e: HttpClientErrorException) {
            log.warn("Apple authorization code 교환 거절: {}", e.statusCode)
            throw ApiException(ErrorCode.INVALID_ID_TOKEN)
        } catch (e: Exception) {
            log.warn("Apple 서버 응답 없음: {}", e.message)
            throw ApiException(ErrorCode.PROVIDER_UNAVAILABLE)
        }
    }

    /** Apple 연결 끊기. 실패하면 예외를 그대로 던진다 (Kafka 가 다시 시도). */
    fun revoke(refreshToken: String, clientId: String) {
        val form = LinkedMultiValueMap<String, String>().apply {
            add("client_id", clientId)
            add("client_secret", clientSecret(clientId))
            add("token", refreshToken)
            add("token_type_hint", "refresh_token")
        }
        restClient.post().uri(REVOKE_URL)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .toBodilessEntity()
    }

    private fun clientSecret(clientId: String): String {
        val now = clock.instant()
        secrets[clientId]?.let { (secret, expiresAt) -> if (expiresAt.isAfter(now.plusSeconds(300))) return secret }

        val expiresAt = now.plus(Duration.ofHours(1))
        val claims = JWTClaimsSet.Builder()
            .issuer(props.apple.teamId)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(expiresAt))
            .audience("https://appleid.apple.com")
            .subject(clientId)
            .build()
        val jwt = SignedJWT(JWSHeader.Builder(JWSAlgorithm.ES256).keyID(props.apple.keyId).build(), claims)
        jwt.sign(ECDSASigner(privateKey))
        return jwt.serialize().also { secrets[clientId] = it to expiresAt }
    }

    companion object {
        private const val TOKEN_URL = "https://appleid.apple.com/auth/token"
        private const val REVOKE_URL = "https://appleid.apple.com/auth/revoke"
    }
}
