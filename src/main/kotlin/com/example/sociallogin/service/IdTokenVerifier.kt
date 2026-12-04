package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Hashing
import com.example.sociallogin.domain.Provider
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSVerifier
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration

data class IdTokenClaims(
    val sub: String,
    val email: String?,
    val name: String?,
    val picture: String?,
)

/**
 * 소셜 서비스의 ID 토큰을 서버가 직접 확인한다 (TRD 5장 "서버의 ID 토큰 확인 순서").
 * 하나라도 틀리면 INVALID_ID_TOKEN.
 */
@Component
class IdTokenVerifier(
    private val jwks: JwkLookup,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * @param audiences 우리 앱의 aud 값들 (클라이언트 ID, 번들 ID, 채널 ID 등)
     * @param rawNonce 서버가 발급한 nonce. Apple 은 SHA-256 값으로 비교한다.
     */
    fun verify(provider: Provider, idToken: String, audiences: Set<String>, rawNonce: String): IdTokenClaims {
        if (audiences.isEmpty()) {
            log.warn("{} 의 aud 설정(클라이언트 ID)이 없어 ID 토큰을 확인할 수 없어요", provider)
            invalid()
        }
        val jwt = runCatching { SignedJWT.parse(idToken) }.getOrElse { invalid() }

        // 1. kid 로 공개 키 찾기 / 2. 서명 확인
        if (jwt.header.algorithm != ALGORITHMS.getValue(provider)) invalid()
        val kid = jwt.header.keyID ?: invalid()
        val key = jwks.find(provider, kid) ?: invalid()
        val verified = runCatching { jwt.verify(verifierFor(key)) }.getOrDefault(false)
        if (!verified) invalid()

        val claims = jwt.jwtClaimsSet
        // 3. iss
        if (claims.issuer !in ISSUERS.getValue(provider)) invalid()
        // 4. aud
        if (claims.audience.none { it in audiences }) invalid()
        // 5. exp (시계 차이 60초까지 봐줌)
        val exp = claims.expirationTime?.toInstant() ?: invalid()
        if (exp.plus(CLOCK_SKEW).isBefore(clock.instant())) invalid()
        // 6. nonce
        val expectedNonce = if (provider == Provider.APPLE) Hashing.sha256Hex(rawNonce) else rawNonce
        if (claims.getStringClaim("nonce") != expectedNonce) invalid()
        // 7. sub
        val sub = claims.subject?.takeIf { it.isNotBlank() } ?: invalid()

        return IdTokenClaims(
            sub = sub,
            email = claims.getStringClaim("email"),
            name = claims.getStringClaim("name"),
            picture = claims.getStringClaim("picture"),
        )
    }

    private fun verifierFor(key: JWK): JWSVerifier = when (key) {
        is RSAKey -> RSASSAVerifier(key)
        is ECKey -> ECDSAVerifier(key)
        else -> invalid()
    }

    private fun invalid(): Nothing = throw ApiException(ErrorCode.INVALID_ID_TOKEN)

    companion object {
        private val CLOCK_SKEW = Duration.ofSeconds(60)
        private val ALGORITHMS = mapOf(
            Provider.GOOGLE to JWSAlgorithm.RS256,
            Provider.APPLE to JWSAlgorithm.RS256,
            Provider.LINE to JWSAlgorithm.ES256,
        )
        private val ISSUERS = mapOf(
            Provider.GOOGLE to setOf("accounts.google.com", "https://accounts.google.com"),
            Provider.APPLE to setOf("https://appleid.apple.com"),
            Provider.LINE to setOf("https://access.line.me"),
        )
    }
}
