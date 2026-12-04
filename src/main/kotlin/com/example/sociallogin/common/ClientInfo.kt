package com.example.sociallogin.common

import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

/** 지금 요청의 IP와 User-Agent. 요청 밖(Kafka 소비자 등)에서는 둘 다 null. */
data class ClientInfo(val ip: String?, val userAgent: String?) {
    companion object {
        fun current(): ClientInfo {
            val request = (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.request
                ?: return ClientInfo(null, null)
            return ClientInfo(ipOf(request), request.getHeader("User-Agent")?.take(500))
        }

        fun ipOf(request: HttpServletRequest): String =
            request.getHeader("X-Forwarded-For")?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: request.remoteAddr
    }
}
