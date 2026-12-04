package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.AuthPrincipal
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.common.Hashing
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.AuthSession
import com.example.sociallogin.domain.Device
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.RefreshToken
import com.example.sociallogin.domain.RefreshTokenStatus
import com.example.sociallogin.domain.SessionStatus
import com.example.sociallogin.domain.User
import com.example.sociallogin.dto.TokenResponse
import com.example.sociallogin.event.AuthEventPublisher
import com.example.sociallogin.repository.RefreshTokenRepository
import com.example.sociallogin.repository.SessionRepository
import com.example.sociallogin.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class IssuedTokens(val accessToken: String, val refreshToken: String, val expiresIn: Long, val sessionId: UUID)

/**
 * 세션과 토큰 (TRD 6장).
 *
 * 잠그는 순서는 항상 회원 → 세션 → 리프레시 토큰이다. 순서가 같아야 서로 기다리다 멈추지(교착) 않는다.
 */
@Service
class SessionService(
    private val sessionRepository: SessionRepository,
    private val refreshTokenRepository: RefreshTokenRepository,
    private val userRepository: UserRepository,
    private val accessTokens: AccessTokenService,
    private val statusCache: SessionStatusCache,
    private val events: AuthEventPublisher,
    private val props: AppProperties,
    private val clock: Clock,
) {

    /**
     * 기기 종류별 1대 제한: 같은 종류의 활성 세션을 REPLACED 로 바꾸고 새 세션을 만든다.
     * DB 의 조건부 유일 인덱스가 마지막으로 규칙을 지킨다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun start(user: User, device: Device): IssuedTokens {
        userRepository.findByIdForUpdate(user.id)
        val now = clock.instant()

        sessionRepository.findByUserIdAndDeviceTypeAndStatus(user.id, device.type, SessionStatus.ACTIVE).forEach {
            end(it, SessionStatus.REPLACED, now)
            events.loginHistory(LoginEvent.SESSION_REPLACED, user.id, deviceType = it.deviceType, sessionId = it.id)
        }
        // Hibernate 는 INSERT 를 UPDATE 보다 먼저 보내므로, 이전 세션 변경을 먼저 반영해 유일 인덱스에 걸리지 않게 한다.
        sessionRepository.flush()

        val session = sessionRepository.save(
            AuthSession(
                userId = user.id,
                deviceType = device.type,
                deviceId = device.id,
                deviceOs = device.os,
                deviceModel = device.model,
                appVersion = device.appVersion,
                createdAt = now,
                lastUsedAt = now,
            ),
        )
        return issueTokens(session, now)
    }

    /**
     * 리프레시 토큰 교체. 이미 바꾼(ROTATED) 토큰이 다시 오면 훔쳐 쓴 것으로 보고 세션을 끝낸다.
     * 세션을 끝낸 뒤 오류를 돌려줘야 하므로 ApiException 이 나도 롤백하지 않는다.
     */
    @Transactional(noRollbackFor = [ApiException::class])
    fun refresh(rawToken: String): TokenResponse {
        val hash = Hashing.sha256Hex(rawToken)
        val sessionId = refreshTokenRepository.findSessionIdByTokenHash(hash)
            ?: throw ApiException(ErrorCode.REFRESH_TOKEN_INVALID)
        // 세션을 먼저 잠근다. 같은 토큰으로 동시에 두 번 오면 두 번째는 여기서 기다렸다가 ROTATED 를 보게 된다.
        val session = sessionRepository.findByIdForUpdate(sessionId) ?: throw ApiException(ErrorCode.REFRESH_TOKEN_INVALID)
        val token = refreshTokenRepository.findByTokenHash(hash) ?: throw ApiException(ErrorCode.REFRESH_TOKEN_INVALID)
        val now = clock.instant()

        if (session.status != SessionStatus.ACTIVE) throw endedSessionError(session.status)

        when (token.status) {
            RefreshTokenStatus.ROTATED -> {
                end(session, SessionStatus.REVOKED, now)
                events.loginHistory(LoginEvent.REFRESH_REUSE, session.userId, deviceType = session.deviceType, sessionId = session.id)
                throw ApiException(ErrorCode.REFRESH_TOKEN_REUSED)
            }
            RefreshTokenStatus.REVOKED -> throw ApiException(ErrorCode.REFRESH_TOKEN_INVALID)
            RefreshTokenStatus.ACTIVE -> {
                if (!token.expiresAt.isAfter(now)) throw ApiException(ErrorCode.REFRESH_TOKEN_INVALID)
                token.status = RefreshTokenStatus.ROTATED
                session.lastUsedAt = now
                val issued = issueTokens(session, now)
                return TokenResponse(issued.accessToken, issued.refreshToken, issued.expiresIn)
            }
        }
    }

    /** 지금 기기만 로그아웃. 이미 끝난 세션이어도 성공으로 본다. */
    @Transactional
    fun logout(principal: AuthPrincipal) {
        val session = sessionRepository.findByIdForUpdate(principal.sessionId) ?: return
        if (session.status != SessionStatus.ACTIVE) return
        end(session, SessionStatus.LOGGED_OUT, clock.instant())
        events.loginHistory(LoginEvent.LOGOUT, session.userId, deviceType = session.deviceType, sessionId = session.id)
    }

    /** 탈퇴: 이 회원의 모든 기기 로그아웃 */
    @Transactional(propagation = Propagation.MANDATORY)
    fun revokeAll(userId: UUID) {
        val now = clock.instant()
        sessionRepository.findByUserIdAndStatusOrderByCreatedAt(userId, SessionStatus.ACTIVE)
            .forEach { end(it, SessionStatus.REVOKED, now) }
    }

    @Transactional(readOnly = true)
    fun activeSessions(userId: UUID): List<AuthSession> =
        sessionRepository.findByUserIdAndStatusOrderByCreatedAt(userId, SessionStatus.ACTIVE)

    private fun end(session: AuthSession, status: SessionStatus, now: Instant) {
        session.end(status, now)
        refreshTokenRepository.changeStatusBySessionId(session.id)
        statusCache.updateAfterCommit(session.id, status)
    }

    private fun issueTokens(session: AuthSession, now: Instant): IssuedTokens {
        val raw = Hashing.randomToken(32)
        refreshTokenRepository.save(
            RefreshToken(
                sessionId = session.id,
                tokenHash = Hashing.sha256Hex(raw),
                expiresAt = now.plus(props.jwt.refreshTokenTtl),
                createdAt = now,
            ),
        )
        val access = accessTokens.issue(session.userId, session.id, session.deviceType)
        return IssuedTokens(access, raw, accessTokens.expiresInSeconds, session.id)
    }

    private fun endedSessionError(status: SessionStatus) =
        if (status == SessionStatus.REPLACED) ApiException(ErrorCode.SESSION_REPLACED) else ApiException(ErrorCode.SESSION_ENDED)
}
