package com.example.sociallogin.service

import com.example.sociallogin.common.Hashing
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.Provider
import org.springframework.stereotype.Component
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 비밀 값을 다루는 두 가지 일.
 * - Apple 리프레시 토큰 AES-256-GCM 암호화 (TRD 11장)
 * - 탈퇴 기록용 HMAC-SHA256 (고유 번호를 되돌릴 수 없게, TRD 7장)
 */
@Component
class SecretCipher(props: AppProperties) {
    private val random = SecureRandom()

    private val aesKey = SecretKeySpec(
        decodeKey(props.security.appleTokenEncKey, "APPLE_TOKEN_ENC_KEY"), "AES",
    )
    private val hmacKey = decodeKey(props.security.withdrawalHmacKey, "WITHDRAWAL_HMAC_KEY")

    fun encrypt(plain: String): ByteArray {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(TAG_BITS, iv))
        return iv + cipher.doFinal(plain.toByteArray())
    }

    fun decrypt(encrypted: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(TAG_BITS, encrypted, 0, IV_BYTES))
        return String(cipher.doFinal(encrypted, IV_BYTES, encrypted.size - IV_BYTES))
    }

    /** provider:sub 를 HMAC 한 값. 탈퇴 기록은 이 값으로만 찾는다. */
    fun withdrawalHmac(provider: Provider, sub: String): String = Hashing.hmacSha256Hex(hmacKey, "${provider.name}:$sub")

    private fun decodeKey(base64: String, name: String): ByteArray {
        require(base64.isNotBlank()) { "$name 설정이 없어요. 32바이트 키를 base64로 넣어 주세요 (openssl rand -base64 32)." }
        val bytes = Base64.getDecoder().decode(base64.trim())
        require(bytes.size == 32) { "$name 는 32바이트여야 해요. 지금은 ${bytes.size}바이트예요." }
        return bytes
    }

    companion object {
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
