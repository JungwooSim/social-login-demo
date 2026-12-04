package com.example.sociallogin.event

import com.example.sociallogin.common.ClientInfo
import com.example.sociallogin.common.afterCommit
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.DeviceType
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.Provider
import com.example.sociallogin.dto.AppleRevokeMessage
import com.example.sociallogin.dto.LoginHistoryMessage
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import java.time.Clock
import java.util.UUID

/**
 * 인증 이벤트를 Kafka 로 보낸다. DB 트랜잭션이 커밋된 뒤에만 보낸다
 * (롤백된 로그인이 기록되거나, 롤백된 탈퇴로 Apple 연결이 끊기지 않게).
 */
@Component
class AuthEventPublisher(
    private val kafka: KafkaTemplate<String, String>,
    private val objectMapper: ObjectMapper,
    private val props: AppProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun loginHistory(
        event: LoginEvent,
        userId: UUID?,
        provider: Provider? = null,
        deviceType: DeviceType? = null,
        sessionId: UUID? = null,
    ) {
        // IP·User-Agent 는 요청 스레드에서 지금 읽어 둔다.
        val client = ClientInfo.current()
        val message = LoginHistoryMessage(
            userId, event, provider, deviceType, sessionId, client.ip, client.userAgent, clock.instant(),
        )
        afterCommit { send(props.kafka.loginHistoryTopic, userId?.toString(), message) }
    }

    fun appleRevoke(message: AppleRevokeMessage) =
        afterCommit { send(props.kafka.appleRevokeTopic, message.userId.toString(), message) }

    private fun send(topic: String, key: String?, payload: Any) {
        kafka.send(topic, key ?: "anonymous", objectMapper.writeValueAsString(payload)).whenComplete { _, error ->
            if (error != null) log.error("Kafka 보내기 실패 topic={}", topic, error)
        }
    }
}
