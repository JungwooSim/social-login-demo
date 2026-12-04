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

/** 리프레시 토큰은 SHA-256 해시만 저장한다. */
@Entity
@Table(name = "refresh_tokens")
class RefreshToken(
    val sessionId: UUID,
    val tokenHash: String,
    val expiresAt: Instant,
    val createdAt: Instant,
    @Id
    val id: UUID = UuidV7.generate(),
) {
    @Enumerated(EnumType.STRING)
    var status: RefreshTokenStatus = RefreshTokenStatus.ACTIVE

    @Version
    protected var version: Long? = null
}
