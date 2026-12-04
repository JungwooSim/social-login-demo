package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.AuthPrincipal
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Ids
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.DeviceType
import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.YearMonth
import java.util.Date
import java.util.UUID

/**
 * 우리 서버의 액세스 토큰 (JWT, ES256, 1시간). 담는 값: sub(회원), sid(세션), dty(기기 종류).
 */
@Service
class AccessTokenService(
    private val props: AppProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private val key: ECKey = if (props.jwt.signingKey.isNotBlank()) {
        ECKey.parse(props.jwt.signingKey)
    } else {
        log.warn("JWT_SIGNING_KEY 가 없어 임시 서명 키를 만들었어요. 서버를 다시 켜면 기존 액세스 토큰은 쓸 수 없어요.")
        ECKeyGenerator(Curve.P_256).keyID(YearMonth.now(clock).toString()).generate()
    }
    private val signer = ECDSASigner(key)
    private val verifier = ECDSAVerifier(key.toPublicJWK())

    val expiresInSeconds: Long get() = props.jwt.accessTokenTtl.seconds

    fun issue(userId: UUID, sessionId: UUID, deviceType: DeviceType): String {
        val now = clock.instant()
        val claims = JWTClaimsSet.Builder()
            .issuer(props.jwt.issuer)
            .subject(Ids.user(userId))
            .claim("sid", Ids.session(sessionId))
            .claim("dty", deviceType.name)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(props.jwt.accessTokenTtl)))
            .build()
        val header = JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.keyID).type(JOSEObjectType.JWT).build()
        return SignedJWT(header, claims).apply { sign(signer) }.serialize()
    }

    fun parse(token: String): AuthPrincipal {
        val claims = try {
            val jwt = SignedJWT.parse(token)
            if (jwt.header.algorithm != JWSAlgorithm.ES256 || !jwt.verify(verifier)) invalid()
            jwt.jwtClaimsSet
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            invalid()
        }
        if (claims.issuer != props.jwt.issuer) invalid()

        val exp = claims.expirationTime ?: invalid()
        if (!exp.toInstant().isAfter(clock.instant())) throw ApiException(ErrorCode.ACCESS_TOKEN_EXPIRED)

        return try {
            AuthPrincipal(
                userId = Ids.parseUser(claims.subject),
                sessionId = Ids.parseSession(claims.getStringClaim("sid")),
                deviceType = DeviceType.valueOf(claims.getStringClaim("dty")),
            )
        } catch (e: Exception) {
            invalid()
        }
    }

    private fun invalid(): Nothing = throw ApiException(ErrorCode.ACCESS_TOKEN_INVALID)
}
