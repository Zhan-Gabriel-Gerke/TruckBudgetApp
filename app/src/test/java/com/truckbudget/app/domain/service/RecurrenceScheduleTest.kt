package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.RepeatFrequency.MONTHLY
import com.truckbudget.app.domain.model.RepeatFrequency.WEEKLY
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurrenceScheduleTest {

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    private fun dates(frequency: RepeatFrequency, anchor: String, count: Int) =
        generateSequence(day(anchor)) { RecurrenceSchedule.nextAfter(frequency, day(anchor), it) }
            .drop(1).take(count).map { LocalDate.ofEpochDay(it).toString() }.toList()

    @Test
    fun weekly_isEverySevenDays_acrossAYear() {
        assertEquals(listOf("2026-12-26", "2027-01-02", "2027-01-09"), dates(WEEKLY, "2026-12-19", 3))
    }

    @Test
    fun monthly_keepsTheDay_andComesBackToThe31stAfterShortMonths() {
        assertEquals(
            listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31"),
            dates(MONTHLY, "2026-12-31", 5),
        )
        assertEquals(listOf("2028-02-29", "2028-03-30"), dates(MONTHLY, "2028-01-30", 2))
        assertEquals(listOf("2029-02-28"), dates(MONTHLY, "2029-01-29", 1))
    }

    @Test
    fun nextAfter_fromADateBetweenTwoDueDates_isTheLaterOne() {
        assertEquals(day("2027-01-15"), RecurrenceSchedule.nextAfter(MONTHLY, day("2026-12-15"), day("2027-01-14")))
        assertEquals(day("2027-02-15"), RecurrenceSchedule.nextAfter(MONTHLY, day("2026-12-15"), day("2027-01-15")))
        assertEquals(day("2026-12-22"), RecurrenceSchedule.nextAfter(WEEKLY, day("2026-12-15"), day("2026-12-21")))
        // Dates before 1970 are negative epoch days.
        assertEquals(day("1960-01-08"), RecurrenceSchedule.nextAfter(WEEKLY, day("1960-01-01"), day("1960-01-02")))
        assertThrows(IllegalArgumentException::class.java) {
            RecurrenceSchedule.nextAfter(WEEKLY, day("2026-12-15"), day("2026-12-14"))
        }
    }

    @Test
    fun datesWaiting_countsEveryDueDateUpToToday() {
        fun waiting(frequency: RepeatFrequency, anchor: String, next: String, today: String) =
            RecurrenceSchedule.datesWaiting(frequency, day(anchor), day(next), day(today))

        assertEquals(0, waiting(WEEKLY, "2026-12-05", "2026-12-12", "2026-12-11"))
        assertEquals(1, waiting(WEEKLY, "2026-12-05", "2026-12-12", "2026-12-18"))
        assertEquals(2, waiting(WEEKLY, "2026-12-05", "2026-12-12", "2026-12-19"))
        // The 31st falls on the last day of short months.
        assertEquals(1, waiting(MONTHLY, "2026-12-31", "2027-01-31", "2027-02-27"))
        assertEquals(2, waiting(MONTHLY, "2026-12-31", "2027-01-31", "2027-02-28"))
        assertEquals(2, waiting(MONTHLY, "2026-12-31", "2027-01-31", "2027-03-30"))
        assertEquals(13, waiting(MONTHLY, "2026-12-31", "2027-01-31", "2028-01-31"))
    }

    @Test
    fun isDueDate_isTrueOnlyForDatesOfTheSchedule_afterTheAnchor() {
        val anchor = day("2026-12-31")
        assertTrue(RecurrenceSchedule.isDueDate(MONTHLY, anchor, day("2027-02-28")))
        assertFalse(RecurrenceSchedule.isDueDate(MONTHLY, anchor, day("2027-03-28")))
        assertFalse(RecurrenceSchedule.isDueDate(MONTHLY, anchor, anchor))
        assertFalse(RecurrenceSchedule.isDueDate(WEEKLY, anchor, anchor - 7))
        assertFalse(RecurrenceSchedule.isDueDate(MONTHLY, LocalDate.MAX.toEpochDay() - 1, LocalDate.MAX.toEpochDay()))
    }
}
