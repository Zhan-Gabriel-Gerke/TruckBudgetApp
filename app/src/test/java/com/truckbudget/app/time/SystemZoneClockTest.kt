package com.truckbudget.app.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SystemZoneClockTest {

    private lateinit var original: TimeZone

    @Before
    fun rememberZone() {
        original = TimeZone.getDefault()
    }

    @After
    fun restoreZone() {
        TimeZone.setDefault(original)
    }

    @Test
    fun theZone_followsTheDeviceDefault_onEveryCall() {
        val instant = Instant.parse("2026-12-12T23:30:00Z")
        val clock = SystemZoneClock(Clock.fixed(instant, ZoneOffset.UTC))

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        assertEquals(ZoneId.of("Europe/London"), clock.zone)
        assertEquals(LocalDate.of(2026, 12, 12), LocalDate.now(clock))

        // The same clock object, after the device moved east: it is already tomorrow there.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals(ZoneId.of("Asia/Tokyo"), clock.zone)
        assertEquals(LocalDate.of(2026, 12, 13), LocalDate.now(clock))
        assertEquals(instant, clock.instant())
    }

    @Test
    fun theInstant_isTheUtcClocks_andWithZoneFixesTheZone() {
        val instant = Instant.parse("2026-12-12T10:00:00Z")
        val clock = SystemZoneClock(Clock.fixed(instant, ZoneOffset.UTC))

        assertEquals(instant.toEpochMilli(), clock.millis())
        val fixed = clock.withZone(ZoneId.of("America/New_York"))
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        assertEquals(ZoneId.of("America/New_York"), fixed.zone)
        assertEquals(instant, fixed.instant())
    }
}
