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

/** 회원의 소셜 계정. 계정 합치기를 하지 않으므로 회원마다 하나다. */
@Entity
@Table(name = "social_accounts")
class SocialAccount(
    val userId: UUID,
    @Enumerated(EnumType.STRING)
    val provider: Provider,
    val providerSub: String,
    var email: String?,
    var isPrivateEmail: Boolean,
    /** Apple 리프레시 토큰을 AES-256-GCM으로 암호화한 값. 탈퇴 때 Apple 연결 끊기에 쓴다. */
    var appleRefreshTokenEnc: ByteArray?,
    /** 위 토큰을 받은 client_id (iOS 번들 ID 또는 Android용 서비스 ID). 연결 끊기 때 같은 값을 써야 한다. */
    var appleClientId: String?,
    val createdAt: Instant,
    @Id
    val id: UUID = UuidV7.generate(),
) {
    @Version
    protected var version: Long? = null

    fun updateAppleToken(token: AppleToken) {
        appleRefreshTokenEnc = token.encrypted
        appleClientId = token.clientId
    }
}

/** 암호화한 Apple 리프레시 토큰과 그 토큰을 받은 client_id */
class AppleToken(val encrypted: ByteArray, val clientId: String)
