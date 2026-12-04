package com.example.sociallogin.dto

import com.example.sociallogin.domain.DeviceType
import com.example.sociallogin.domain.Provider
import java.time.OffsetDateTime

data class UserResponse(
    val id: String,
    val name: String?,
    val email: String?,
    val profileImageUrl: String?,
    val provider: Provider,
)

data class MeResponse(
    val id: String,
    val name: String?,
    val email: String?,
    val profileImageUrl: String?,
    val provider: Provider,
    val sessions: List<SessionResponse>,
)

data class SessionResponse(
    val deviceType: DeviceType,
    val deviceModel: String?,
    val lastUsedAt: OffsetDateTime,
    val current: Boolean,
)

data class WithdrawResponse(
    val deleteScheduledAt: OffsetDateTime,
    val rejoinAvailableAt: OffsetDateTime,
)
