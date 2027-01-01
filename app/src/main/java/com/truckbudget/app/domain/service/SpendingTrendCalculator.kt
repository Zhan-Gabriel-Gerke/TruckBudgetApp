package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** How much time one column of the trend covers. */
enum class BucketSize { DAY, WEEK, MONTH, YEAR }

/** One column of the trend: the spending dated from [start] to [end], both inclusive. */
data class TrendBucket(val start: LocalDate, val end: LocalDate, val totalMinor: Long)

/** The period's spending over time, zero-filled: every bucket of the span is present. */
data class SpendingTrend(val size: BucketSize, val buckets: List<TrendBucket>) {
    val maxMinor: Long get() = buckets.maxOfOrNull { it.totalMinor } ?: 0L

    /** The bucket with the most spending, the earliest of equals. */
    val highest: TrendBucket get() = buckets.maxBy { it.totalMinor }

    /** Buckets without spending that have begun by [today]; later ones have had no chance to. */
    fun emptyBucketsUpTo(today: LocalDate): Int = buckets.count { it.totalMinor == 0L && !it.start.isAfter(today) }
}

/**
 * Cuts a period's daily totals into the columns of the trend strip.
 *
 * - Day: no trend (one column says nothing the total does not).
 * - Week and Month: one column per day.
 * - Year: one column per month.
 * - Custom and All time: by the length of the span: days up to 31 days, weeks up to 90 days,
 *   months up to 36 months, years beyond. All time spans its first to its last day with
 *   spending.
 *
 * A trend with fewer than two columns, or more years than [MAX_YEARS], is not drawn either. Pure `Long` arithmetic; a bucket
 * total that does not fit in a `Long` throws.
 */
object SpendingTrendCalculator {

    const val DAILY_UP_TO_DAYS = 31L
    const val WEEKLY_UP_TO_DAYS = 90L
    const val MONTHLY_UP_TO_MONTHS = 36L

    /** Longer spans come from a mistyped or imported date far from the rest. */
    const val MAX_YEARS = 200

    /** The bucket size for [period] over [span], or `null` when the period gets no trend. */
    fun bucketSize(period: DatePeriod, span: ClosedRange<LocalDate>): BucketSize? = when (period.kind) {
        PeriodKind.DAY -> null
        PeriodKind.WEEK, PeriodKind.MONTH -> BucketSize.DAY
        PeriodKind.YEAR -> BucketSize.MONTH
        PeriodKind.CUSTOM, PeriodKind.ALL_TIME -> adaptiveSize(span)
    }

    /** The adaptive rule for ranges of any length. */
    fun adaptiveSize(span: ClosedRange<LocalDate>): BucketSize {
        val days = ChronoUnit.DAYS.between(span.start, span.endInclusive) + 1
        val months = ChronoUnit.MONTHS.between(
            YearMonth.from(span.start),
            YearMonth.from(span.endInclusive),
        ) + 1
        return when {
            days <= DAILY_UP_TO_DAYS -> BucketSize.DAY
            days <= WEEKLY_UP_TO_DAYS -> BucketSize.WEEK
            months <= MONTHLY_UP_TO_MONTHS -> BucketSize.MONTH
            else -> BucketSize.YEAR
        }
    }

    /**
     * The trend of [period] from its [days] (days with spending, any order), or `null` when the
     * period gets no trend: a single day, no spending at all, fewer than two columns, or too many years.
     *
     * @param firstDayOfWeek Where weekly columns start; the first and last are cut to the span.
     * @throws ArithmeticException If a bucket total does not fit in a `Long`.
     */
    fun build(period: DatePeriod, days: List<DailyTotal>, firstDayOfWeek: DayOfWeek): SpendingTrend? {
        if (days.isEmpty()) return null
        val span = spanOf(period, days) ?: return null
        val size = bucketSize(period, span) ?: return null
        if (size == BucketSize.YEAR && span.endInclusive.year - span.start.year >= MAX_YEARS) return null
        val buckets = bucketsOf(span, size, firstDayOfWeek)
        if (buckets.size < 2) return null
        val totals = LongArray(buckets.size)
        days.forEach { day ->
            val date = LocalDate.ofEpochDay(day.epochDay)
            val index = indexOf(buckets, date)
            if (index >= 0) totals[index] = Math.addExact(totals[index], day.totalMinor)
        }
        return SpendingTrend(
            size = size,
            buckets = buckets.mapIndexed { index, (start, end) -> TrendBucket(start, end, totals[index]) },
        )
    }

    /** The period's own dates, or for All time the first to the last day with spending. */
    private fun spanOf(period: DatePeriod, days: List<DailyTotal>): ClosedRange<LocalDate>? {
        val start = period.start
        val end = period.end
        if (start != null && end != null) return start..end
        val first = LocalDate.ofEpochDay(days.minOf { it.epochDay })
        val last = LocalDate.ofEpochDay(days.maxOf { it.epochDay })
        return (start ?: first)..(end ?: last)
    }

    private fun bucketsOf(
        span: ClosedRange<LocalDate>,
        size: BucketSize,
        firstDayOfWeek: DayOfWeek,
    ): List<Pair<LocalDate, LocalDate>> {
        val result = ArrayList<Pair<LocalDate, LocalDate>>()
        var cursor = span.start
        while (!cursor.isAfter(span.endInclusive)) {
            val naturalEnd = when (size) {
                BucketSize.DAY -> cursor
                BucketSize.WEEK -> cursor.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)).plusDays(6)
                BucketSize.MONTH -> YearMonth.from(cursor).atEndOfMonth()
                BucketSize.YEAR -> LocalDate.of(cursor.year, 12, 31)
            }
            val end = minOf(naturalEnd, span.endInclusive)
            result += cursor to end
            cursor = end.plusDays(1)
        }
        return result
    }

    /** Binary search over consecutive, non-overlapping buckets. */
    private fun indexOf(buckets: List<Pair<LocalDate, LocalDate>>, date: LocalDate): Int {
        var low = 0
        var high = buckets.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val (start, end) = buckets[mid]
            when {
                date.isBefore(start) -> high = mid - 1
                date.isAfter(end) -> low = mid + 1
                else -> return mid
            }
        }
        return -1
    }
}
