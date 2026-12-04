package com.example.sociallogin.domain

import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

/** 로그인·로그아웃·탈퇴 기록. 토큰 값은 절대 넣지 않는다. 3개월 보관. */
@Entity
@Table(name = "login_histories")
class LoginHistory(
    val userId: UUID?,
    @Enumerated(EnumType.STRING)
    val event: LoginEvent,
    @Enumerated(EnumType.STRING)
    val provider: Provider?,
    @Enumerated(EnumType.STRING)
    val deviceType: DeviceType?,
    val sessionId: UUID?,
    val ip: String?,
    val userAgent: String?,
    val createdAt: Instant,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)
