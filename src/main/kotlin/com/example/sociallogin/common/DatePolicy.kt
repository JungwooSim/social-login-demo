package com.example.sociallogin.common

import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * 30일·60일 날짜 계산을 이 한 곳에서만 한다 (TRD 15장 Q5, 위험 R7).
 * 날짜 단위, 한국 시간 기준. 예: 12월 3일 탈퇴 → 1월 2일 0시 파기, 2월 1일 0시부터 다시 가입.
 */
@Component
class DatePolicy(private val clock: Clock) {

    fun now(): Instant = clock.instant()

    /** 이 시각부터 탈퇴를 되돌릴 수 없고, 정리 작업이 개인정보를 지운다. */
    fun deleteScheduledAt(withdrawnAt: Instant): Instant = kstStartOfDayPlus(withdrawnAt, GRACE_DAYS)

    /** 이 시각부터 같은 소셜 계정으로 다시 가입할 수 있다. */
    fun rejoinAvailableAt(withdrawnAt: Instant): Instant = kstStartOfDayPlus(withdrawnAt, REJOIN_DAYS)

    /** withdrawn_at 이 이 시각보다 앞이면 파기 대상이다. (= deleteScheduledAt <= now) */
    fun purgeCutoff(now: Instant): Instant = kstStartOfDayPlus(now, -(GRACE_DAYS - 1))

    fun toKst(instant: Instant): OffsetDateTime = instant.atZone(KST).toOffsetDateTime()

    fun rejoinRestricted(rejoinAvailableAt: Instant): ApiException {
        val date = rejoinAvailableAt.atZone(KST)
        return ApiException(
            ErrorCode.REJOIN_RESTRICTED,
            "${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일부터 다시 가입할 수 있어요",
            mapOf("rejoin_available_at" to toKst(rejoinAvailableAt)),
        )
    }

    private fun kstStartOfDayPlus(instant: Instant, days: Long): Instant =
        instant.atZone(KST).toLocalDate().plusDays(days).atStartOfDay(KST).toInstant()

    companion object {
        val KST: ZoneId = ZoneId.of("Asia/Seoul")
        const val GRACE_DAYS = 30L
        const val REJOIN_DAYS = 60L
    }
}
