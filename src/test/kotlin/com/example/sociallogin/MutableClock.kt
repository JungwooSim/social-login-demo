package com.example.sociallogin

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** 테스트에서 시간을 옮길 수 있는 시계 (30일·60일을 기다리지 않기 위해) */
class MutableClock(@Volatile private var current: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = current
    fun set(instant: Instant) { current = instant }
    fun advance(duration: Duration) { current = current.plus(duration) }
}

@TestConfiguration
class TestClockConfig {
    @Bean
    @Primary
    fun mutableClock() = MutableClock(Instant.parse("2026-12-03T01:00:00Z"))
}
