package com.example.sociallogin.common

import com.example.sociallogin.domain.SessionStatus
import com.example.sociallogin.service.AccessTokenService
import com.example.sociallogin.service.SessionStatusCache
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * @Authenticated 가 붙은 API의 액세스 토큰을 확인한다.
 * 서명만 보면 밀려난 기기도 1시간 동안 쓸 수 있으므로, 요청마다 세션 상태를 확인한다 (TRD 6장).
 */
@Component
class AuthInterceptor(
    private val accessTokens: AccessTokenService,
    private val sessionStatusCache: SessionStatusCache,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val annotation = (handler as? HandlerMethod)?.getMethodAnnotation(Authenticated::class.java) ?: return true

        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        if (header == null || !header.startsWith("Bearer ")) throw ApiException(ErrorCode.ACCESS_TOKEN_INVALID)
        val principal = accessTokens.parse(header.removePrefix("Bearer ").trim())

        if (!annotation.allowEndedSession) {
            when (sessionStatusCache.status(principal.sessionId)) {
                SessionStatus.ACTIVE -> Unit
                SessionStatus.REPLACED -> throw ApiException(ErrorCode.SESSION_REPLACED)
                else -> throw ApiException(ErrorCode.SESSION_ENDED)
            }
        }
        request.setAttribute(PRINCIPAL, principal)
        return true
    }

    companion object {
        const val PRINCIPAL = "authPrincipal"
    }
}
