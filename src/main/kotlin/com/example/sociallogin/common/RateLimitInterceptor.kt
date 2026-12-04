package com.example.sociallogin.common

import com.example.sociallogin.config.AppProperties
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 같은 IP에서 /v1/auth 아래 요청을 1분에 30번까지만 받는다 (TRD 11장).
 * TRD대로 처음에는 서버 메모리에서 센다. 서버가 여러 대가 되면 Redis나 WAF로 옮긴다.
 */
@Component
class RateLimitInterceptor(
    private val props: AppProperties,
    private val clock: Clock,
) : HandlerInterceptor {

    private class Window(val minute: Long) {
        val count = AtomicInteger()
    }

    private val windows = ConcurrentHashMap<String, Window>()

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val nowMillis = clock.millis()
        val minute = nowMillis / 60_000
        val ip = ClientInfo.ipOf(request)
        val window = windows.compute(ip) { _, old -> if (old == null || old.minute != minute) Window(minute) else old }!!

        if (windows.size > 10_000) windows.entries.removeIf { it.value.minute < minute }

        if (window.count.incrementAndGet() > props.rateLimit.authPerMinute) {
            val retryAfter = 60 - (nowMillis / 1000 % 60)
            throw ApiException(ErrorCode.TOO_MANY_REQUESTS, details = mapOf("retry_after" to retryAfter))
        }
        return true
    }
}
