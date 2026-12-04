package com.example.sociallogin

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Hashing
import com.example.sociallogin.domain.Provider
import com.example.sociallogin.service.IdTokenVerifier
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Date
import kotlin.test.assertEquals

/** TRD 5장 "서버의 ID 토큰 확인 순서" */
class IdTokenVerifierTest {
    private val now = Instant.parse("2026-12-03T01:00:00Z")
    private val key: RSAKey = RSAKeyGenerator(2048).keyID("k1").generate()
    private val otherKey: RSAKey = RSAKeyGenerator(2048).keyID("k1").generate()
    private val verifier = IdTokenVerifier({ _, kid -> if (kid == "k1") key.toPublicJWK() else null }, Clock.fixed(now, ZoneOffset.UTC))

    private fun token(
        signWith: RSAKey = key,
        iss: String = "https://accounts.google.com",
        aud: String = "client-1",
        exp: Instant = now.plusSeconds(600),
        nonce: String = "n-1",
    ): String {
        val claims = JWTClaimsSet.Builder().issuer(iss).audience(aud).subject("sub-1")
            .expirationTime(Date.from(exp)).claim("nonce", nonce).claim("email", "a@gmail.com").build()
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), claims)
            .apply { sign(RSASSASigner(signWith)) }.serialize()
    }

    private fun assertInvalid(block: () -> Unit) =
        assertEquals(ErrorCode.INVALID_ID_TOKEN, assertThrows<ApiException> { block() }.code)

    @Test
    fun `올바른 토큰`() {
        val claims = verifier.verify(Provider.GOOGLE, token(), setOf("client-1"), "n-1")
        assertEquals("sub-1", claims.sub)
        assertEquals("a@gmail.com", claims.email)
    }

    @Test
    fun `다른 키로 서명`() = assertInvalid { verifier.verify(Provider.GOOGLE, token(signWith = otherKey), setOf("client-1"), "n-1") }

    @Test
    fun `다른 앱용 토큰 (aud)`() = assertInvalid { verifier.verify(Provider.GOOGLE, token(aud = "other"), setOf("client-1"), "n-1") }

    @Test
    fun `발급자가 다름 (iss)`() = assertInvalid { verifier.verify(Provider.GOOGLE, token(iss = "https://evil.com"), setOf("client-1"), "n-1") }

    @Test
    fun `nonce 가 다름`() = assertInvalid { verifier.verify(Provider.GOOGLE, token(), setOf("client-1"), "n-2") }

    @Test
    fun `만료는 60초까지 봐준다`() {
        verifier.verify(Provider.GOOGLE, token(exp = now.minusSeconds(30)), setOf("client-1"), "n-1")
        assertInvalid { verifier.verify(Provider.GOOGLE, token(exp = now.minusSeconds(90)), setOf("client-1"), "n-1") }
    }

    @Test
    fun `Apple 은 nonce 의 SHA-256 값으로 비교`() {
        val appleToken = token(iss = "https://appleid.apple.com", aud = "com.example.app", nonce = Hashing.sha256Hex("raw"))
        assertEquals("sub-1", verifier.verify(Provider.APPLE, appleToken, setOf("com.example.app"), "raw").sub)
    }

    @Test
    fun `aud 설정이 없으면 거절`() = assertInvalid { verifier.verify(Provider.GOOGLE, token(), emptySet(), "n-1") }
}
