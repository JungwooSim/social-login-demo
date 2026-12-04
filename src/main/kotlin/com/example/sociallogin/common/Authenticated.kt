package com.example.sociallogin.common

import com.example.sociallogin.domain.DeviceType
import java.util.UUID

/**
 * 로그인이 필요한 API에 붙인다. 액세스 토큰을 확인하고 세션 상태도 본다.
 * allowEndedSession = true 이면 이미 끝난 세션도 통과시킨다 (로그아웃은 끝난 세션이어도 204).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Authenticated(val allowEndedSession: Boolean = false)

/** 액세스 토큰에서 꺼낸 값 */
data class AuthPrincipal(val userId: UUID, val sessionId: UUID, val deviceType: DeviceType)
