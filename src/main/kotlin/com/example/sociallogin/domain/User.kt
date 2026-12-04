package com.example.sociallogin.domain

import com.example.sociallogin.common.UuidV7
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "users")
class User(
    var name: String?,
    var email: String?,
    @Column(columnDefinition = "text")
    var profileImageUrl: String?,
    val createdAt: Instant,
    @Id
    val id: UUID = UuidV7.generate(),
) {
    @Enumerated(EnumType.STRING)
    var status: UserStatus = UserStatus.ACTIVE
        protected set

    var withdrawnAt: Instant? = null
        protected set

    @Version
    protected var version: Long? = null

    fun withdraw(now: Instant) {
        status = UserStatus.PENDING_DELETION
        withdrawnAt = now
    }

    fun restore() {
        status = UserStatus.ACTIVE
        withdrawnAt = null
    }
}
