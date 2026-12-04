package com.example.sociallogin

import com.example.sociallogin.service.CleanupBatchService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.OffsetDateTime
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * TRD 13장 핵심 테스트를 서버 쪽에서 확인한다.
 * Docker 의 PostgreSQL(social_login_test), Redis(1번 DB), Kafka(test.* 토픽)를 쓴다.
 * 소셜 서비스 대신 로컬용 가짜 로그인(/v1/dev/login)을 쓴다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig::class)
class AuthFlowTest @Autowired constructor(
    private val mvc: MockMvc,
    private val mapper: ObjectMapper,
    private val jdbc: JdbcTemplate,
    private val redis: StringRedisTemplate,
    private val clock: MutableClock,
    private val batch: CleanupBatchService,
) {
    data class Res(val status: Int, val body: JsonNode)

    @BeforeEach
    fun clean() {
        jdbc.execute("truncate login_histories, refresh_tokens, sessions, withdrawal_records, social_accounts, users")
        redis.connectionFactory!!.connection.use { it.serverCommands().flushDb() }
        clock.set(OffsetDateTime.parse("2026-12-03T10:00:00+09:00").toInstant())
    }

    private fun call(builder: MockHttpServletRequestBuilder, body: Any? = null, token: String? = null): Res {
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body))
        if (token != null) builder.header("Authorization", "Bearer $token")
        val response = mvc.perform(builder).andReturn().response
        val text = response.getContentAsString(StandardCharsets.UTF_8)
        return Res(response.status, if (text.isBlank()) mapper.createObjectNode() else mapper.readTree(text))
    }

    private fun login(provider: String = "GOOGLE", sub: String = "sub-1", type: String = "PHONE", deviceId: String = "phone-a", email: String? = "a@gmail.com") =
        call(
            MockMvcRequestBuilders.post("/v1/dev/login"),
            mapOf("provider" to provider, "sub" to sub, "email" to email, "name" to "홍길동", "device" to mapOf("type" to type, "id" to deviceId)),
        )

    private fun me(token: String) = call(MockMvcRequestBuilders.get("/v1/users/me"), token = token)
    private fun refresh(rt: String) = call(MockMvcRequestBuilders.post("/v1/auth/refresh"), mapOf("refresh_token" to rt))
    private fun Res.code() = body["error"]["code"].asText()
    private fun Res.text(field: String) = body[field].asText()

    @Test
    fun `T1 T2 처음 가입 후 같은 계정으로 다시 로그인하면 같은 회원`() {
        val first = login()
        assertEquals("LOGGED_IN", first.text("result"))
        assertTrue(first.body["is_new_user"].asBoolean())

        val second = login(deviceId = "phone-a")
        assertEquals(false, second.body["is_new_user"].asBoolean())
        assertEquals(first.body["user"]["id"], second.body["user"]["id"])
    }

    @Test
    fun `T5 같은 이메일이어도 로그인 방법이 다르면 다른 회원`() {
        val google = login(provider = "GOOGLE", sub = "g-1", email = "same@gmail.com")
        val apple = login(provider = "APPLE", sub = "a-1", email = "same@gmail.com")
        assertTrue(apple.body["is_new_user"].asBoolean())
        assertNotEquals(google.body["user"]["id"], apple.body["user"]["id"])
    }

    @Test
    fun `T8 T9 T10 기기 종류마다 한 대`() {
        val phoneA = login(type = "PHONE", deviceId = "phone-a")
        val tablet = login(type = "TABLET", deviceId = "tab-a")
        assertEquals(200, me(phoneA.text("access_token")).status, "휴대폰 + 태블릿은 둘 다 유지")

        val phoneB = login(type = "PHONE", deviceId = "phone-b")
        val kicked = me(phoneA.text("access_token"))
        assertEquals(401, kicked.status)
        assertEquals("SESSION_REPLACED", kicked.code())
        assertEquals(200, me(phoneB.text("access_token")).status)
        assertEquals(200, me(tablet.text("access_token")).status, "태블릿은 그대로")
        assertEquals("SESSION_REPLACED", refresh(phoneA.text("refresh_token")).code())
    }

    @Test
    fun `T11 이미 쓴 리프레시 토큰이 다시 오면 그 세션을 끝낸다`() {
        val first = login()
        val rotated = refresh(first.text("refresh_token"))
        assertEquals(200, rotated.status)

        assertEquals("REFRESH_TOKEN_REUSED", refresh(first.text("refresh_token")).code())
        assertEquals("SESSION_ENDED", refresh(rotated.text("refresh_token")).code())
        assertEquals("SESSION_ENDED", me(rotated.text("access_token")).code())
    }

    @Test
    fun `같은 리프레시 토큰 동시 2건은 하나만 성공`() {
        val rt = login().text("refresh_token")
        val pool = Executors.newFixedThreadPool(2)
        val results = pool.invokeAll(List(2) { Callable { refresh(rt) } }).map { it.get() }
        pool.shutdown()
        assertEquals(listOf(200, 401), results.map { it.status }.sorted())
        assertEquals("REFRESH_TOKEN_REUSED", results.first { it.status == 401 }.code())
    }

    @Test
    fun `T7 30일 넘게 쓰지 않으면 리프레시 실패`() {
        val rt = login().text("refresh_token")
        clock.advance(Duration.ofDays(31))
        assertEquals("REFRESH_TOKEN_INVALID", refresh(rt).code())
    }

    @Test
    fun `T13 로그아웃은 지금 기기만`() {
        val phone = login(type = "PHONE")
        val tablet = login(type = "TABLET", deviceId = "tab-a")
        assertEquals(204, call(MockMvcRequestBuilders.post("/v1/auth/logout"), token = phone.text("access_token")).status)
        assertEquals("SESSION_ENDED", me(phone.text("access_token")).code())
        assertEquals(200, me(tablet.text("access_token")).status)
        assertEquals(204, call(MockMvcRequestBuilders.post("/v1/auth/logout"), token = phone.text("access_token")).status, "두 번째도 204")
    }

    @Test
    fun `T14 T15 탈퇴하면 모든 기기 로그아웃, 30일 안에 로그인하면 취소할 수 있다`() {
        val phone = login(type = "PHONE")
        val tablet = login(type = "TABLET", deviceId = "tab-a")

        val withdraw = call(MockMvcRequestBuilders.delete("/v1/users/me"), token = phone.text("access_token"))
        assertEquals(200, withdraw.status)
        assertEquals("2027-01-02T00:00:00+09:00", withdraw.text("delete_scheduled_at"))
        assertEquals("2027-02-01T00:00:00+09:00", withdraw.text("rejoin_available_at"))
        assertEquals("SESSION_ENDED", me(tablet.text("access_token")).code())

        clock.set(OffsetDateTime.parse("2027-01-01T23:00:00+09:00").toInstant())
        val again = login()
        assertEquals("RESTORE_AVAILABLE", again.text("result"))

        val restored = call(
            MockMvcRequestBuilders.post("/v1/users/me/restore"),
            mapOf("restore_token" to again.text("restore_token"), "device" to mapOf("type" to "PHONE", "id" to "phone-a")),
        )
        assertEquals("LOGGED_IN", restored.text("result"))
        assertEquals(phone.body["user"]["id"], restored.body["user"]["id"])
        assertEquals(0, jdbc.queryForObject("select count(*) from withdrawal_records", Int::class.java))
        assertEquals(200, me(restored.text("access_token")).status)
    }

    @Test
    fun `T16 T17 30일 뒤 파기, 60일 동안 다시 가입 제한, 그 뒤 새로 가입`() {
        val phone = login()
        call(MockMvcRequestBuilders.delete("/v1/users/me"), token = phone.text("access_token"))

        // 1월 2일 0시 ~ 04시: 아직 파기 전이지만 되돌릴 수 없다
        clock.set(OffsetDateTime.parse("2027-01-02T01:00:00+09:00").toInstant())
        assertEquals("REJOIN_RESTRICTED", login().code())

        // 04시 정리 작업 → 개인정보 파기
        clock.set(OffsetDateTime.parse("2027-01-02T04:00:00+09:00").toInstant())
        batch.runAll()
        assertEquals(0, jdbc.queryForObject("select count(*) from users", Int::class.java))

        val restricted = login()
        assertEquals(403, restricted.status)
        assertEquals("REJOIN_RESTRICTED", restricted.code())
        assertEquals("2027-02-01T00:00:00+09:00", restricted.body["error"]["details"]["rejoin_available_at"].asText())

        // 2월 1일 0시부터는 정리 작업 전이어도 가입된다
        clock.set(OffsetDateTime.parse("2027-02-01T00:00:00+09:00").toInstant())
        val rejoined = login()
        assertEquals("LOGGED_IN", rejoined.text("result"))
        assertTrue(rejoined.body["is_new_user"].asBoolean())

        clock.set(OffsetDateTime.parse("2027-02-01T04:00:00+09:00").toInstant())
        batch.runAll()
        assertEquals(0, jdbc.queryForObject("select count(*) from withdrawal_records", Int::class.java))
    }

    @Test
    fun `nonce 는 한 번만 쓸 수 있다`() {
        val nonce = call(MockMvcRequestBuilders.post("/v1/auth/nonce"), mapOf("purpose" to "LOGIN")).text("nonce")
        val body = mapOf("id_token" to "x.y.z", "nonce" to nonce, "device" to mapOf("type" to "PHONE", "id" to "p"))
        // 첫 번째: nonce 는 통과, ID 토큰이 가짜라 INVALID_ID_TOKEN (aud 설정도 없음)
        assertEquals("INVALID_ID_TOKEN", call(MockMvcRequestBuilders.post("/v1/auth/google"), body).code())
        assertEquals("INVALID_NONCE", call(MockMvcRequestBuilders.post("/v1/auth/google"), body).code())
    }

    @Test
    fun `오류 응답 형식과 요청 번호`() {
        val response = mvc.perform(
            MockMvcRequestBuilders.post("/v1/auth/google").contentType(MediaType.APPLICATION_JSON).content("{}"),
        ).andReturn().response
        assertEquals(400, response.status)
        assertEquals("INVALID_REQUEST", mapper.readTree(response.contentAsString)["error"]["code"].asText())
        assertTrue(response.getHeader("X-Request-Id")!!.isNotBlank())
        assertEquals("ACCESS_TOKEN_INVALID", me("not-a-token").code())
    }

    @Test
    fun `로그인 기록은 Kafka 를 거쳐 저장된다`() {
        val userId = login().body["user"]["id"].asText().removePrefix("usr_")
        val deadline = System.currentTimeMillis() + 15_000
        var events: List<String> = emptyList()
        while (System.currentTimeMillis() < deadline) {
            events = jdbc.queryForList("select event from login_histories where user_id = ?::uuid", String::class.java, userId)
            if (events.isNotEmpty()) break
            Thread.sleep(200)
        }
        assertEquals(listOf("SIGNUP"), events)
    }
}
