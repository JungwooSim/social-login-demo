package com.example.sociallogin.dto

import com.example.sociallogin.domain.DeviceType
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.Provider
import java.time.Instant
import java.util.UUID

/** Kafka: 로그인 기록 한 건 */
data class LoginHistoryMessage(
    val userId: UUID?,
    val event: LoginEvent,
    val provider: Provider?,
    val deviceType: DeviceType?,
    val sessionId: UUID?,
    val ip: String?,
    val userAgent: String?,
    val createdAt: Instant,
)

/** Kafka: 탈퇴 뒤 Apple 연결 끊기 요청. 토큰은 암호화한 값(base64)만 담는다. */
data class AppleRevokeMessage(
    val userId: UUID,
    val socialAccountId: UUID,
    val appleRefreshTokenEnc: String,
    val appleClientId: String,
)

/** Redis: Android Apple 로그인 결과를 앱에 넘기는 일회용 티켓 (5분) */
data class AppleTicketPayload(
    val socialAccountId: UUID,
    val newUser: Boolean,
    /** 탈퇴 대기 회원이면, 탈퇴 취소 때 저장할 새 Apple 토큰 */
    val appleRefreshTokenEnc: String? = null,
    val appleClientId: String? = null,
)

/** Redis: 탈퇴 취소 토큰 (10분) */
data class RestorePayload(
    val userId: UUID,
    val appleRefreshTokenEnc: String? = null,
    val appleClientId: String? = null,
)
