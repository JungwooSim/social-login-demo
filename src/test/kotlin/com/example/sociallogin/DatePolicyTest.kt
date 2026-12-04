package com.example.sociallogin

import com.example.sociallogin.common.DatePolicy
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** TRD 9장 날짜 예시: 2026-12-03 탈퇴 → 2027-01-02 파기, 2027-02-01 0시부터 다시 가입 */
class DatePolicyTest {
    private val policy = DatePolicy(Clock.systemUTC())
    private fun kst(s: String): Instant = OffsetDateTime.parse(s).toInstant()

    @Test
    fun `30일 60일은 한국 날짜 기준으로 0시부터`() {
        val withdrawnAt = kst("2026-12-03T23:59:00+09:00")
        assertEquals(kst("2027-01-02T00:00:00+09:00"), policy.deleteScheduledAt(withdrawnAt))
        assertEquals(kst("2027-02-01T00:00:00+09:00"), policy.rejoinAvailableAt(withdrawnAt))
    }

    @Test
    fun `UTC로는 전날이어도 한국 날짜로 계산한다`() {
        // UTC 12-02 16:00 = KST 12-03 01:00
        val withdrawnAt = Instant.parse("2026-12-02T16:00:00Z")
        assertEquals(kst("2027-01-02T00:00:00+09:00"), policy.deleteScheduledAt(withdrawnAt))
    }

    @Test
    fun `파기 대상은 1월 2일 0시부터`() {
        val withdrawnAt = kst("2026-12-03T10:00:00+09:00")
        assertFalse(withdrawnAt.isBefore(policy.purgeCutoff(kst("2027-01-01T23:59:00+09:00"))))
        assertTrue(withdrawnAt.isBefore(policy.purgeCutoff(kst("2027-01-02T04:00:00+09:00"))))
    }
}
