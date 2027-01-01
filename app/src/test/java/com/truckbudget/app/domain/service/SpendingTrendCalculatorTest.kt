package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.DatePeriod
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SpendingTrendCalculatorTest {

    private fun date(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
    private fun day(date: LocalDate, minor: Long) = DailyTotal(date.toEpochDay(), minor)
    private val monday = DayOfWeek.MONDAY

    @Test
    fun aDay_getsNoTrend() {
        val period = DatePeriod.Day(date(2026, 12, 12))
        assertNull(SpendingTrendCalculator.build(period, listOf(day(date(2026, 12, 12), 100)), monday))
    }

    @Test
    fun noSpending_getsNoTrend() {
        assertNull(SpendingTrendCalculator.build(DatePeriod.Month(YearMonth.of(2026, 12)), emptyList(), monday))
    }

    @Test
    fun aWeek_hasSevenDailyColumns_zeroFilled() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.Week(date(2026, 12, 7)),
            listOf(day(date(2026, 12, 7), 100), day(date(2026, 12, 9), 250)),
            monday,
        )!!
        assertEquals(BucketSize.DAY, trend.size)
        assertEquals(listOf(100L, 0L, 250L, 0L, 0L, 0L, 0L), trend.buckets.map { it.totalMinor })
        assertEquals(250L, trend.maxMinor)
    }

    @Test
    fun emptyBuckets_areCountedUpToToday_andTheHighestIsTheFirstOfEquals() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.Week(date(2026, 12, 7)),
            listOf(day(date(2026, 12, 7), 250), day(date(2026, 12, 9), 250)),
            monday,
        )!!
        assertEquals(date(2026, 12, 7), trend.highest.start)
        assertEquals(0, trend.emptyBucketsUpTo(date(2026, 12, 7)))
        assertEquals(2, trend.emptyBucketsUpTo(date(2026, 12, 10)))
        assertEquals(5, trend.emptyBucketsUpTo(date(2027, 1, 1)))
    }

    @Test
    fun aMonth_hasOneColumnPerDay_includingLeapDay() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.Month(YearMonth.of(2028, 2)),
            listOf(day(date(2028, 2, 29), 7)),
            monday,
        )!!
        assertEquals(29, trend.buckets.size)
        assertEquals(7L, trend.buckets.last().totalMinor)
    }

    @Test
    fun aYear_hasTwelveMonthlyColumns_summingTheirDays() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.Year(2026),
            listOf(day(date(2026, 1, 1), 100), day(date(2026, 1, 31), 50), day(date(2026, 12, 31), 9)),
            monday,
        )!!
        assertEquals(BucketSize.MONTH, trend.size)
        assertEquals(12, trend.buckets.size)
        assertEquals(150L, trend.buckets.first().totalMinor)
        assertEquals(9L, trend.buckets.last().totalMinor)
        assertEquals(date(2026, 2, 1), trend.buckets[1].start)
        assertEquals(date(2026, 2, 28), trend.buckets[1].end)
    }

    @Test
    fun adaptiveSize_followsTheSpanThresholds() {
        val start = date(2026, 1, 1)
        fun size(days: Long) = SpendingTrendCalculator.adaptiveSize(start..start.plusDays(days - 1))
        assertEquals(BucketSize.DAY, size(31))
        assertEquals(BucketSize.WEEK, size(32))
        assertEquals(BucketSize.WEEK, size(90))
        assertEquals(BucketSize.MONTH, size(91))
        // 36 calendar months: January 2026 to December 2028.
        assertEquals(BucketSize.MONTH, SpendingTrendCalculator.adaptiveSize(start..date(2028, 12, 31)))
        assertEquals(BucketSize.YEAR, SpendingTrendCalculator.adaptiveSize(start..date(2029, 1, 1)))
    }

    @Test
    fun customWeekly_columnsFollowTheWeekStart_andAreCutToTheRange() {
        // Thursday 3 December to Monday 11 January: 40 days, so weekly columns.
        val range = DatePeriod.Custom(date(2026, 12, 3), date(2027, 1, 11))
        val trend = SpendingTrendCalculator.build(range, listOf(day(date(2026, 12, 3), 10), day(date(2027, 1, 11), 20)), monday)!!
        assertEquals(BucketSize.WEEK, trend.size)
        val first = trend.buckets.first()
        assertEquals(date(2026, 12, 3), first.start)
        // Cut at the Sunday that ends the week.
        assertEquals(date(2026, 12, 6), first.end)
        assertEquals(date(2026, 12, 7), trend.buckets[1].start)
        assertEquals(date(2027, 1, 11), trend.buckets.last().end)
        assertEquals(30L, trend.buckets.sumOf { it.totalMinor })
    }

    @Test
    fun allTime_spansItsFirstToItsLastDay_andPicksYearsForALongHistory() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.AllTime,
            listOf(day(date(2019, 6, 1), 1), day(date(2026, 12, 12), 2), day(date(2023, 3, 3), 3)),
            monday,
        )!!
        assertEquals(BucketSize.YEAR, trend.size)
        assertEquals(date(2019, 6, 1), trend.buckets.first().start)
        assertEquals(date(2026, 12, 12), trend.buckets.last().end)
        assertEquals((2019..2026).count(), trend.buckets.size)
        assertEquals(3L, trend.buckets.single { it.start.year == 2023 }.totalMinor)
    }

    @Test
    fun allTime_onASingleDay_getsNoTrend() {
        assertNull(SpendingTrendCalculator.build(DatePeriod.AllTime, listOf(day(date(2026, 1, 1), 5)), monday))
    }

    @Test
    fun allTime_withinAMonth_isDaily() {
        val trend = SpendingTrendCalculator.build(
            DatePeriod.AllTime,
            listOf(day(date(2026, 12, 1), 5), day(date(2026, 12, 10), 5)),
            monday,
        )!!
        assertEquals(BucketSize.DAY, trend.size)
        assertEquals(10, trend.buckets.size)
    }

    @Test
    fun aDateFarFromTheRest_getsNoTrend_ratherThanMillionsOfColumns() {
        val far = listOf(day(date(2026, 1, 1), 5), day(LocalDate.MAX, 5))
        assertNull(SpendingTrendCalculator.build(DatePeriod.AllTime, far, monday))
        fun years(count: Int) = listOf(day(date(2000, 1, 1), 5), day(date(2000 + count - 1, 1, 1), 5))
        assertEquals(200, SpendingTrendCalculator.build(DatePeriod.AllTime, years(200), monday)!!.buckets.size)
        assertNull(SpendingTrendCalculator.build(DatePeriod.AllTime, years(201), monday))
    }

    @Test
    fun aBucketPastLong_throws() {
        assertThrows(ArithmeticException::class.java) {
            SpendingTrendCalculator.build(
                DatePeriod.Year(2026),
                listOf(day(date(2026, 1, 1), Long.MAX_VALUE), day(date(2026, 1, 2), 1)),
                monday,
            )
        }
    }
}
