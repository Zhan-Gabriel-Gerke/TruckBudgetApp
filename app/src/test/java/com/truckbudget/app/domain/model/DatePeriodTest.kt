package com.truckbudget.app.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DatePeriodTest {

    private fun date(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    @Test
    fun week_startsOnTheLocalesFirstDay_mondayOrSunday() {
        // Wednesday 16 December 2026.
        val wednesday = date(2026, 12, 16)

        val monday = DatePeriod.containing(PeriodKind.WEEK, wednesday, DayOfWeek.MONDAY)
        assertEquals(date(2026, 12, 14), monday.start)
        assertEquals(date(2026, 12, 20), monday.end)

        val sunday = DatePeriod.containing(PeriodKind.WEEK, wednesday, DayOfWeek.SUNDAY)
        assertEquals(date(2026, 12, 13), sunday.start)
        assertEquals(date(2026, 12, 19), sunday.end)
    }

    @Test
    fun week_onItsFirstDay_startsThatDay() {
        val monday = date(2026, 12, 14)
        assertEquals(monday, DatePeriod.containing(PeriodKind.WEEK, monday, DayOfWeek.MONDAY).start)
    }

    @Test
    fun week_acrossTheNewYear_keepsSevenDays() {
        val week = DatePeriod.containing(PeriodKind.WEEK, date(2027, 1, 1), DayOfWeek.MONDAY)
        assertEquals(date(2026, 12, 28), week.start)
        assertEquals(date(2027, 1, 3), week.end)
        assertTrue(week.contains(date(2026, 12, 31)))
        assertEquals(date(2027, 1, 4), week.next()!!.start)
    }

    @Test
    fun month_boundsIncludeLeapFebruary_andMoveAcrossTheYear() {
        val february = DatePeriod.Month(YearMonth.of(2028, 2))
        assertEquals(date(2028, 2, 29), february.end)
        assertEquals(DatePeriod.Month(YearMonth.of(2027, 1)), DatePeriod.Month(YearMonth.of(2026, 12)).next())
        assertEquals(DatePeriod.Month(YearMonth.of(2026, 12)), DatePeriod.Month(YearMonth.of(2027, 1)).previous())
    }

    @Test
    fun year_andDay_bounds() {
        val year = DatePeriod.Year(2026)
        assertEquals(date(2026, 1, 1), year.start)
        assertEquals(date(2026, 12, 31), year.end)
        assertEquals(DatePeriod.Year(2025), year.previous())
        val day = DatePeriod.Day(date(2026, 12, 31))
        assertEquals(day.start, day.end)
        assertEquals(DatePeriod.Day(date(2027, 1, 1)), day.next())
    }

    @Test
    fun allTime_isOpen_containsEverything_andCannotMove() {
        assertNull(DatePeriod.AllTime.start)
        assertNull(DatePeriod.AllTime.endEpochDay)
        assertTrue(DatePeriod.AllTime.contains(LocalDate.of(1900, 1, 1)))
        assertTrue(DatePeriod.AllTime.contains(LocalDate.of(2999, 1, 1)))
        assertNull(DatePeriod.AllTime.previous())
        assertNull(DatePeriod.AllTime.next())
    }

    @Test
    fun custom_rejectsAnEndBeforeItsStart_andStepsByItsOwnLength() {
        assertThrows(IllegalArgumentException::class.java) {
            DatePeriod.Custom(date(2026, 12, 10), date(2026, 12, 9))
        }
        val range = DatePeriod.Custom(date(2026, 12, 1), date(2026, 12, 10))
        assertEquals(10L, range.lengthInDays)
        assertEquals(DatePeriod.Custom(date(2026, 11, 21), date(2026, 11, 30)), range.previous())
        assertEquals(DatePeriod.Custom(date(2026, 12, 11), date(2026, 12, 20)), range.next())
    }

    @Test
    fun containsIsInclusiveAtBothEnds() {
        val month = DatePeriod.Month(YearMonth.of(2026, 12))
        assertTrue(month.contains(date(2026, 12, 1)))
        assertTrue(month.contains(date(2026, 12, 31)))
        assertFalse(month.contains(date(2026, 11, 30)))
        assertFalse(month.contains(date(2027, 1, 1)))
    }

    @Test
    fun fromBounds_rebuildsEveryKind_andRefusesDamagedBounds() {
        val periods = listOf(
            DatePeriod.Day(date(2026, 12, 12)),
            DatePeriod.Week(date(2026, 12, 7)),
            DatePeriod.Month(YearMonth.of(2026, 12)),
            DatePeriod.Year(2026),
            DatePeriod.Custom(date(2026, 11, 20), date(2026, 12, 3)),
            DatePeriod.AllTime,
        )
        periods.forEach { period ->
            assertEquals(period, DatePeriod.fromBounds(period.kind, period.startEpochDay, period.endEpochDay))
        }
        val december1 = date(2026, 12, 1).toEpochDay()
        // A "month" that does not end on its last day, all time with bounds, a reversed range.
        assertNull(DatePeriod.fromBounds(PeriodKind.MONTH, december1, december1 + 5))
        assertNull(DatePeriod.fromBounds(PeriodKind.ALL_TIME, december1, december1))
        assertNull(DatePeriod.fromBounds(PeriodKind.CUSTOM, december1, december1 - 1))
        assertNull(DatePeriod.fromBounds(PeriodKind.DAY, null, december1))
        assertNull(DatePeriod.fromBounds(PeriodKind.DAY, Long.MAX_VALUE, Long.MAX_VALUE))
    }
}
