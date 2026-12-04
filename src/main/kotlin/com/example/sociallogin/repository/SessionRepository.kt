package com.example.sociallogin.repository

import com.example.sociallogin.domain.AuthSession
import com.example.sociallogin.domain.DeviceType
import com.example.sociallogin.domain.SessionStatus
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface SessionRepository : JpaRepository<AuthSession, UUID> {
    fun findByUserIdAndDeviceTypeAndStatus(userId: UUID, deviceType: DeviceType, status: SessionStatus): List<AuthSession>

    fun findByUserIdAndStatusOrderByCreatedAt(userId: UUID, status: SessionStatus): List<AuthSession>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from AuthSession s where s.id = :id")
    fun findByIdForUpdate(id: UUID): AuthSession?

    @Query("select s.status from AuthSession s where s.id = :id")
    fun findStatusById(id: UUID): SessionStatus?
}
