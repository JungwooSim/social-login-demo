package com.example.sociallogin.domain

import com.example.sociallogin.common.UuidV7
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

/** 로그인 한 번 = 세션 하나. 회원은 기기 종류마다 활성 세션을 하나만 가진다. */
@Entity
@Table(name = "sessions")
class AuthSession(
    val userId: UUID,
    @Enumerated(EnumType.STRING)
    val deviceType: DeviceType,
    val deviceId: String,
    val deviceOs: String?,
    val deviceModel: String?,
    val appVersion: String?,
    val createdAt: Instant,
    var lastUsedAt: Instant,
    @Id
    val id: UUID = UuidV7.generate(),
) {
    @Enumerated(EnumType.STRING)
    var status: SessionStatus = SessionStatus.ACTIVE
        protected set

    var endedAt: Instant? = null
        protected set

    @Version
    protected var version: Long? = null

    fun end(newStatus: SessionStatus, now: Instant) {
        require(newStatus != SessionStatus.ACTIVE)
        status = newStatus
        endedAt = now
    }
}
