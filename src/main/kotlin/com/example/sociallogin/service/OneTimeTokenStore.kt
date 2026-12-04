package com.example.sociallogin.service

import com.example.sociallogin.common.Hashing
import com.example.sociallogin.domain.NoncePurpose
import com.example.sociallogin.dto.AppleTicketPayload
import com.example.sociallogin.dto.NonceResponse
import com.example.sociallogin.dto.RestorePayload
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * 한 번만 쓰는 값들을 Redis에 보관한다. 꺼낼 때 지우므로(GETDEL) 두 번 쓸 수 없다.
 * - nonce, state: 10분
 * - Apple 티켓: 5분
 * - 탈퇴 취소 토큰: 10분
 */
@Component
class OneTimeTokenStore(
    private val redis: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) {
    fun issueNonce(purpose: NoncePurpose): NonceResponse {
        val nonce = Hashing.randomToken()
        redis.opsForValue().set("auth:nonce:$nonce", purpose.name, NONCE_TTL)
        val state = if (purpose == NoncePurpose.APPLE_WEB) {
            Hashing.randomToken().also { redis.opsForValue().set("auth:state:$it", nonce, NONCE_TTL) }
        } else {
            null
        }
        return NonceResponse(nonce, state, NONCE_TTL.seconds)
    }

    /** 서버가 발급했고 아직 쓰지 않은 nonce 이면 true. 바로 "사용함"이 된다. */
    fun consumeNonce(nonce: String): Boolean =
        redis.opsForValue().getAndDelete("auth:nonce:$nonce") == NoncePurpose.LOGIN.name

    /** Android Apple 로그인: state 로 nonce 를 찾고, 둘 다 사용 처리한다. */
    fun consumeState(state: String): String? {
        val nonce = redis.opsForValue().getAndDelete("auth:state:$state") ?: return null
        return nonce.takeIf { redis.opsForValue().getAndDelete("auth:nonce:$it") != null }
    }

    fun issueAppleTicket(payload: AppleTicketPayload): String = issue("auth:apple-ticket", payload, TICKET_TTL)

    fun consumeAppleTicket(ticket: String): AppleTicketPayload? = consume("auth:apple-ticket", ticket)

    fun issueRestoreToken(payload: RestorePayload): String = issue("auth:restore", payload, RESTORE_TTL)

    fun consumeRestoreToken(token: String): RestorePayload? = consume("auth:restore", token)

    private fun issue(prefix: String, payload: Any, ttl: Duration): String {
        val token = Hashing.randomToken()
        redis.opsForValue().set("$prefix:$token", objectMapper.writeValueAsString(payload), ttl)
        return token
    }

    private inline fun <reified T> consume(prefix: String, token: String): T? =
        redis.opsForValue().getAndDelete("$prefix:$token")?.let { objectMapper.readValue(it, T::class.java) }

    companion object {
        val NONCE_TTL: Duration = Duration.ofMinutes(10)
        val TICKET_TTL: Duration = Duration.ofMinutes(5)
        val RESTORE_TTL: Duration = Duration.ofMinutes(10)
    }
}
