package com.truckbudget.app.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SystemLocalDaysTest {

    /** A clock that runs on the test's virtual time, from [start], in a zone the test can move. */
    private class VirtualClock(
        private val scope: TestScope,
        private val start: Instant,
        var zoneId: ZoneId = ZoneOffset.UTC,
    ) : Clock() {
        override fun getZone(): ZoneId = zoneId

        override fun withZone(zone: ZoneId): Clock = VirtualClock(scope, start, zone)

        override fun instant(): Instant = start.plusMillis(scope.testScheduler.currentTime)
    }

    @Test
    fun todayMovesOn_atLocalMidnight() = runTest {
        val clock = VirtualClock(this, Instant.parse("2026-12-12T23:59:00Z"))
        val days = mutableListOf<LocalDate>()
        backgroundScope.launch { SystemLocalDays(clock, emptyFlow()).today().toList(days) }

        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 12, 12)), days)

        advanceTimeBy(59_000)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 12, 12)), days)

        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13)), days)

        // And again a day later, with no repeats in between.
        advanceTimeBy(24 * 60 * 60 * 1_000L)
        runCurrent()
        assertEquals(
            listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 14)),
            days,
        )
    }

    @Test
    fun aZoneChange_isReadAtOnce_notAtTheOldZonesMidnight() = runTest {
        val clock = VirtualClock(this, Instant.parse("2026-12-12T23:00:00Z"))
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val days = mutableListOf<LocalDate>()
        backgroundScope.launch { SystemLocalDays(clock, changes).today().toList(days) }
        runCurrent()
        assertEquals(listOf(LocalDate.of(2026, 12, 12)), days)

        // The person lands two hours east: it is 01:00 on the 13th there.
        clock.zoneId = ZoneOffset.ofHours(2)
        changes.tryEmit(Unit)
        runCurrent()

        assertEquals(listOf(LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13)), days)
    }
}
