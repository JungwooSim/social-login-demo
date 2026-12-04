package com.example.sociallogin.event

import com.example.sociallogin.domain.LoginHistory
import com.example.sociallogin.dto.LoginHistoryMessage
import com.example.sociallogin.repository.LoginHistoryRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

/** Kafka 로 받은 로그인 기록을 login_histories 에 저장한다. */
@Component
class LoginHistoryConsumer(
    private val repository: LoginHistoryRepository,
    private val objectMapper: ObjectMapper,
) {
    @KafkaListener(
        topics = ["\${app.kafka.login-history-topic}"],
        groupId = "\${spring.application.name}-login-history",
    )
    fun consume(payload: String) {
        val m = objectMapper.readValue(payload, LoginHistoryMessage::class.java)
        repository.save(
            LoginHistory(m.userId, m.event, m.provider, m.deviceType, m.sessionId, m.ip, m.userAgent, m.createdAt),
        )
    }
}
