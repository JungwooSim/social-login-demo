package com.example.sociallogin.service

import com.example.sociallogin.common.DatePolicy
import com.example.sociallogin.config.AppProperties
import com.example.sociallogin.domain.SessionStatus
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import javax.sql.DataSource

/**
 * 정리 작업 (TRD 10장). 매일 새벽 4시(KST) 한 번.
 * 서버가 여러 대여도 한 대에서만 돌도록 PostgreSQL advisory lock 을 잡는다.
 * nonce 정리(TRD 4번)는 Redis TTL 이 대신하므로 없다.
 */
@Service
class CleanupBatchService(
    private val dataSource: DataSource,
    private val jdbc: JdbcTemplate,
    private val tx: TransactionTemplate,
    private val datePolicy: DatePolicy,
    private val statusCache: SessionStatusCache,
    private val props: AppProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    data class JobResult(val name: String, val processed: Int, val failed: Int)

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    fun scheduled() {
        if (props.batch.enabled) runAll()
    }

    fun runAll(): List<JobResult> {
        dataSource.connection.use { conn ->
            val locked = conn.prepareStatement("select pg_try_advisory_lock(?)").use { ps ->
                ps.setLong(1, LOCK_ID)
                ps.executeQuery().use { rs -> rs.next() && rs.getBoolean(1) }
            }
            if (!locked) {
                log.info("다른 서버가 정리 작업 중이라 건너뜁니다")
                return emptyList()
            }
            try {
                val now = datePolicy.now()
                return listOf(
                    run("1. 개인정보 파기") { purgeWithdrawnUsers(now) },
                    run("2. 탈퇴 기록 삭제") { deleteExpiredWithdrawalRecords(now) },
                    run("3. 끝난 세션 정리") { cleanSessions(now) },
                    run("5. 로그인 기록 정리") { deleteOldLoginHistories(now) },
                )
            } finally {
                conn.prepareStatement("select pg_advisory_unlock(?)").use { ps ->
                    ps.setLong(1, LOCK_ID)
                    ps.execute()
                }
            }
        }
    }

    private fun run(name: String, job: () -> Pair<Int, Int>): JobResult {
        val started = System.currentTimeMillis()
        return try {
            val (processed, failed) = job()
            log.info("정리 작업 [{}] 처리 {}건, 실패 {}건, {}ms", name, processed, failed, System.currentTimeMillis() - started)
            JobResult(name, processed, failed)
        } catch (e: Exception) {
            log.error("정리 작업 [{}] 실패. 다음 날 이어서 처리됩니다", name, e)
            JobResult(name, 0, -1)
        }
    }

    /** 1. 탈퇴 후 30일 지난 회원: 회원 한 명씩 한 트랜잭션으로 지운다. login_histories.user_id 는 남긴다. */
    private fun purgeWithdrawnUsers(now: Instant): Pair<Int, Int> {
        val cutoff = utc(datePolicy.purgeCutoff(now))
        var processed = 0
        val failed = mutableSetOf<UUID>()
        while (true) {
            val ids = jdbc.queryForList(
                "select id from users where status = 'PENDING_DELETION' and withdrawn_at < ? order by withdrawn_at limit ?",
                UUID::class.java, cutoff, CHUNK,
            ).filterNot { it in failed }
            if (ids.isEmpty()) break
            ids.forEach { id ->
                try {
                    tx.executeWithoutResult {
                        jdbc.update("delete from refresh_tokens where session_id in (select id from sessions where user_id = ?)", id)
                        jdbc.update("delete from sessions where user_id = ?", id)
                        jdbc.update("delete from social_accounts where user_id = ?", id)
                        jdbc.update("delete from users where id = ? and status = 'PENDING_DELETION'", id)
                    }
                    processed++
                } catch (e: Exception) {
                    log.error("회원 파기 실패 user_id={}", id, e)
                    failed += id
                }
            }
        }
        return processed to failed.size
    }

    /** 2. 다시 가입할 수 있는 날이 지난 탈퇴 기록 삭제 */
    private fun deleteExpiredWithdrawalRecords(now: Instant): Pair<Int, Int> =
        deleteInChunks(
            "delete from withdrawal_records where id in (select id from withdrawal_records where rejoin_available_at <= ? limit ?)",
            utc(now),
        ) to 0

    /** 3. 끝나고 30일 지난 세션은 삭제, 30일 넘게 쓰지 않은 활성 세션은 EXPIRED */
    private fun cleanSessions(now: Instant): Pair<Int, Int> {
        val cutoff = utc(now.minus(java.time.Duration.ofDays(30)))
        var processed = 0

        while (true) {
            val ids = jdbc.queryForList(
                "select id from sessions where status <> 'ACTIVE' and ended_at < ? limit ?", UUID::class.java, cutoff, CHUNK,
            )
            if (ids.isEmpty()) break
            tx.executeWithoutResult {
                ids.forEach { id ->
                    jdbc.update("delete from refresh_tokens where session_id = ?", id)
                    jdbc.update("delete from sessions where id = ?", id)
                }
            }
            processed += ids.size
        }

        while (true) {
            val ids = jdbc.queryForList(
                "select id from sessions where status = 'ACTIVE' and last_used_at < ? limit ?", UUID::class.java, cutoff, CHUNK,
            )
            if (ids.isEmpty()) break
            tx.executeWithoutResult {
                ids.forEach { id ->
                    jdbc.update("update refresh_tokens set status = 'REVOKED' where session_id = ? and status = 'ACTIVE'", id)
                    jdbc.update("update sessions set status = 'EXPIRED', ended_at = ?, version = version + 1 where id = ?", utc(now), id)
                }
            }
            ids.forEach { statusCache.put(it, SessionStatus.EXPIRED) }
            processed += ids.size
        }
        return processed to 0
    }

    /** 5. 3개월 지난 로그인 기록 삭제 */
    private fun deleteOldLoginHistories(now: Instant): Pair<Int, Int> {
        val cutoff = now.atZone(DatePolicy.KST).minusMonths(3).toInstant()
        return deleteInChunks(
            "delete from login_histories where id in (select id from login_histories where created_at < ? limit ?)",
            utc(cutoff),
        ) to 0
    }

    /** 한 번에 500건씩 지운다. DB 를 오래 붙잡지 않기 위해서다. */
    private fun deleteInChunks(sql: String, cutoff: OffsetDateTime): Int {
        var total = 0
        while (true) {
            val deleted = jdbc.update(sql, cutoff, CHUNK)
            total += deleted
            if (deleted < CHUNK) return total
        }
    }

    private fun utc(instant: Instant): OffsetDateTime = instant.atOffset(ZoneOffset.UTC)

    companion object {
        private const val LOCK_ID = 7_340_001L
        private const val CHUNK = 500
    }
}
