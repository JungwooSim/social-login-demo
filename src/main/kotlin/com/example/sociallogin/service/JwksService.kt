package com.example.sociallogin.service

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode
import com.example.sociallogin.domain.Provider
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.jwk.JWKSet
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.time.Duration

/** kid(키 번호)로 소셜 서비스의 공개 키를 찾는다. */
fun interface JwkLookup {
    fun find(provider: Provider, kid: String): JWK?
}

/**
 * 소셜 서비스의 공개 키 목록(JWKS)을 Redis에 1시간 보관한다 (TRD 5장).
 * - 모르는 kid 가 오면 한 번 새로 받아 온다.
 * - 받아 올 수 없으면 마지막으로 받은 키를 계속 쓴다 (TRD 위험 R5).
 */
@Service
class JwksService(
    private val redis: StringRedisTemplate,
    private val restClient: RestClient,
) : JwkLookup {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun find(provider: Provider, kid: String): JWK? {
        load(cacheKey(provider))?.getKeyByKeyId(kid)?.let { return it }

        val fetched = fetch(provider)
        if (fetched != null) {
            redis.opsForValue().set(cacheKey(provider), fetched, CACHE_TTL)
            redis.opsForValue().set(lastKey(provider), fetched)
            return JWKSet.parse(fetched).getKeyByKeyId(kid)
        }

        val last = load(lastKey(provider)) ?: throw ApiException(ErrorCode.PROVIDER_UNAVAILABLE)
        log.warn("{} JWKS를 받지 못해 마지막으로 받은 키를 씁니다", provider)
        return last.getKeyByKeyId(kid)
    }

    private fun fetch(provider: Provider): String? = try {
        restClient.get().uri(JWKS_URLS.getValue(provider)).retrieve().body(String::class.java)
            ?.also { JWKSet.parse(it) }
    } catch (e: Exception) {
        log.warn("{} JWKS 받기 실패: {}", provider, e.message)
        null
    }

    private fun load(key: String): JWKSet? = redis.opsForValue().get(key)?.let {
        runCatching { JWKSet.parse(it) }.getOrNull()
    }

    private fun cacheKey(provider: Provider) = "jwks:${provider.name}"
    private fun lastKey(provider: Provider) = "jwks:last:${provider.name}"

    companion object {
        private val CACHE_TTL = Duration.ofHours(1)
        val JWKS_URLS = mapOf(
            Provider.GOOGLE to "https://www.googleapis.com/oauth2/v3/certs",
            Provider.APPLE to "https://appleid.apple.com/auth/keys",
            Provider.LINE to "https://api.line.me/oauth2/v2.1/certs",
        )
    }
}
