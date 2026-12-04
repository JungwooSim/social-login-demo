package com.example.sociallogin.service

import com.example.sociallogin.common.afterCommit
import com.example.sociallogin.domain.SessionStatus
import com.example.sociallogin.repository.SessionRepository
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.UUID

/**
 * 요청마다 하는 세션 상태 확인을 Redis에 1시간 보관한다.
 *
 * - 읽을 때: 캐시에 없으면 DB에서 읽어 "없을 때만" 넣는다 (setIfAbsent).
 * - 바뀔 때: 커밋 뒤에 새 상태로 덮어쓴다.
 * 이렇게 하면 읽는 쪽이 옛 상태를 늦게 넣어도 바뀐 상태를 덮어쓰지 못한다.
 */
@Component
class SessionStatusCache(
    private val redis: StringRedisTemplate,
    private val sessionRepository: SessionRepository,
) {
    fun status(sessionId: UUID): SessionStatus? {
        redis.opsForValue().get(key(sessionId))?.let { return SessionStatus.valueOf(it) }
        val status = sessionRepository.findStatusById(sessionId) ?: return null
        redis.opsForValue().setIfAbsent(key(sessionId), status.name, TTL)
        return status
    }

    fun updateAfterCommit(sessionId: UUID, status: SessionStatus) = afterCommit { put(sessionId, status) }

    fun put(sessionId: UUID, status: SessionStatus) {
        redis.opsForValue().set(key(sessionId), status.name, TTL)
    }

    private fun key(sessionId: UUID) = "session:status:$sessionId"

    companion object {
        private val TTL = Duration.ofHours(1)
    }
}
