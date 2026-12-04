package com.example.sociallogin.common

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID

/** 만든 시간 순서로 정렬되는 UUID v7 (TRD 7장 공통 규칙) */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(epochMillis: Long = System.currentTimeMillis()): UUID {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        for (i in 0 until 6) {
            bytes[i] = (epochMillis shr (40 - 8 * i)).toByte()
        }
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x70).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val buffer = ByteBuffer.wrap(bytes)
        return UUID(buffer.long, buffer.long)
    }
}
