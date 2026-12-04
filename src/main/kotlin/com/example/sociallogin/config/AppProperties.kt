package com.example.sociallogin.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("app")
data class AppProperties(
    val jwt: Jwt = Jwt(),
    val google: Google = Google(),
    val apple: Apple = Apple(),
    val line: Line = Line(),
    val security: Security = Security(),
    val appLinkHost: String = "app.example.com",
    val devLogin: DevLogin = DevLogin(),
    val rateLimit: RateLimit = RateLimit(),
    val kafka: Kafka = Kafka(),
    val batch: Batch = Batch(),
) {
    data class Jwt(
        val issuer: String = "social-login",
        val signingKey: String = "",
        val accessTokenTtl: Duration = Duration.ofHours(1),
        val refreshTokenTtl: Duration = Duration.ofDays(30),
    )

    data class Google(val clientIds: List<String> = emptyList())

    data class Apple(
        val teamId: String = "",
        val keyId: String = "",
        val bundleId: String = "",
        val serviceId: String = "",
        val privateKey: String = "",
        val redirectUri: String = "",
    ) {
        /** Apple 서버와 이야기할 수 있는지 (.p8 키 등이 있는지) */
        val configured: Boolean get() = teamId.isNotBlank() && keyId.isNotBlank() && privateKey.isNotBlank()
    }

    data class Line(val channelId: String = "")

    data class Security(val withdrawalHmacKey: String = "", val appleTokenEncKey: String = "")

    data class DevLogin(val enabled: Boolean = false)

    data class RateLimit(val authPerMinute: Int = 30)

    data class Kafka(
        val loginHistoryTopic: String = "auth.login-history",
        val appleRevokeTopic: String = "auth.apple-revoke",
    )

    data class Batch(val enabled: Boolean = true)
}
