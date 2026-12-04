package com.example.sociallogin.common

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.MDC
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

/** 모든 응답에 X-Request-Id(요청 추적 번호)를 넣고, 서버 기록에도 같은 번호를 남긴다. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestIdFilter : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val requestId = request.getHeader(HEADER)?.takeIf { it.isNotBlank() && it.length <= 64 } ?: UUID.randomUUID().toString()
        MDC.put("request_id", requestId)
        response.setHeader(HEADER, requestId)
        try {
            chain.doFilter(request, response)
        } finally {
            MDC.remove("request_id")
        }
    }

    companion object {
        const val HEADER = "X-Request-Id"
    }
}
