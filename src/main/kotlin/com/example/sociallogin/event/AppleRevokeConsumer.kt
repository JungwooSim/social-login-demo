package com.example.sociallogin.event

import com.example.sociallogin.dto.AppleRevokeMessage
import com.example.sociallogin.service.AppleClient
import com.example.sociallogin.service.SecretCipher
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.retry.annotation.Backoff
import org.springframework.kafka.annotation.DltHandler
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.annotation.RetryableTopic
import org.springframework.stereotype.Component
import java.util.Base64

/**
 * 탈퇴 뒤 Apple 연결 끊기 (TRD 9장).
 * 실패하면 1분, 10분, 1시간 뒤 다시 시도하고, 그래도 실패하면 DLT 로 보내 오류 기록을 남긴다.
 */
@Component
class AppleRevokeConsumer(
    private val appleClient: AppleClient,
    private val cipher: SecretCipher,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @RetryableTopic(
        attempts = "4",
        backoff = Backoff(delay = 60_000, multiplier = 10.0, maxDelay = 3_600_000),
        numPartitions = "1",
        replicationFactor = "1",
    )
    @KafkaListener(
        topics = ["\${app.kafka.apple-revoke-topic}"],
        groupId = "\${spring.application.name}-apple-revoke",
    )
    fun consume(payload: String) {
        val message = objectMapper.readValue(payload, AppleRevokeMessage::class.java)
        if (!appleClient.configured) {
            log.warn("Apple 설정이 없어 연결 끊기를 건너뜁니다 social_account_id={}", message.socialAccountId)
            return
        }
        val refreshToken = cipher.decrypt(Base64.getDecoder().decode(message.appleRefreshTokenEnc))
        appleClient.revoke(refreshToken, message.appleClientId)
        log.info("Apple 연결 끊기 완료 social_account_id={}", message.socialAccountId)
    }

    @DltHandler
    fun failed(payload: String) {
        val message = runCatching { objectMapper.readValue(payload, AppleRevokeMessage::class.java) }.getOrNull()
        log.error(
            "APPLE_REVOKE_FAILED 다시 시도를 모두 실패했어요. 사람이 확인해야 해요. user_id={} social_account_id={}",
            message?.userId, message?.socialAccountId,
        )
    }
}
