package com.example.sociallogin.repository

import com.example.sociallogin.domain.RefreshToken
import com.example.sociallogin.domain.RefreshTokenStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface RefreshTokenRepository : JpaRepository<RefreshToken, UUID> {

    fun findByTokenHash(tokenHash: String): RefreshToken?

    /** 엔티티를 읽지 않고 세션 번호만 꺼낸다. 세션을 잠근 뒤 토큰을 새로 읽기 위해서다. */
    @Query("select r.sessionId from RefreshToken r where r.tokenHash = :tokenHash")
    fun findSessionIdByTokenHash(tokenHash: String): UUID?

    @Modifying
    @Query("update RefreshToken r set r.status = :to where r.sessionId = :sessionId and r.status = :from")
    fun changeStatusBySessionId(
        sessionId: UUID,
        from: RefreshTokenStatus = RefreshTokenStatus.ACTIVE,
        to: RefreshTokenStatus = RefreshTokenStatus.REVOKED,
    ): Int
}
