package com.truckbudget.app.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** The kinds of period spending can be read over, in the order the page offers them. */
enum class PeriodKind { DAY, WEEK, MONTH, YEAR, ALL_TIME, CUSTOM }

/**
 * A span of accounting dates, both ends inclusive. Accounting dates are local dates
 * (`LocalDate.toEpochDay()`), so no period ever depends on a time zone.
 *
 * [start] and [end] are `null` only for [AllTime], whose bounds are open.
 */
sealed interface DatePeriod {
    val kind: PeriodKind
    val start: LocalDate?
    val end: LocalDate?

    val startEpochDay: Long? get() = start?.toEpochDay()
    val endEpochDay: Long? get() = end?.toEpochDay()

    fun contains(date: LocalDate): Boolean =
        (start?.let { !date.isBefore(it) } ?: true) && (end?.let { !date.isAfter(it) } ?: true)

    /** The period of the same kind and length just before this one; `null` for [AllTime]. */
    fun previous(): DatePeriod?

    /** The period of the same kind and length just after this one; `null` for [AllTime]. */
    fun next(): DatePeriod?

    data class Day(val date: LocalDate) : DatePeriod {
        override val kind get() = PeriodKind.DAY
        override val start: LocalDate get() = date
        override val end: LocalDate get() = date
        override fun previous() = Day(date.minusDays(1))
        override fun next() = Day(date.plusDays(1))
    }

    /** Seven days from [firstDay], which is already the locale's first day of the week. */
    data class Week(val firstDay: LocalDate) : DatePeriod {
        override val kind get() = PeriodKind.WEEK
        override val start: LocalDate get() = firstDay
        override val end: LocalDate get() = firstDay.plusDays(6)
        override fun previous() = Week(firstDay.minusWeeks(1))
        override fun next() = Week(firstDay.plusWeeks(1))
    }

    data class Month(val month: YearMonth) : DatePeriod {
        override val kind get() = PeriodKind.MONTH
        override val start: LocalDate get() = month.atDay(1)
        override val end: LocalDate get() = month.atEndOfMonth()
        override fun previous() = Month(month.minusMonths(1))
        override fun next() = Month(month.plusMonths(1))
    }

    data class Year(val year: Int) : DatePeriod {
        override val kind get() = PeriodKind.YEAR
        override val start: LocalDate get() = LocalDate.of(year, 1, 1)
        override val end: LocalDate get() = LocalDate.of(year, 12, 31)
        override fun previous() = Year(year - 1)
        override fun next() = Year(year + 1)
    }

    data object AllTime : DatePeriod {
        override val kind get() = PeriodKind.ALL_TIME
        override val start: LocalDate? get() = null
        override val end: LocalDate? get() = null
        override fun previous(): DatePeriod? = null
        override fun next(): DatePeriod? = null
    }

    /** Any range the person picks. Moving steps by the range's own length. */
    data class Custom(override val start: LocalDate, override val end: LocalDate) : DatePeriod {
        init {
            require(!end.isBefore(start)) { "A range cannot end ($end) before it starts ($start)" }
        }

        override val kind get() = PeriodKind.CUSTOM

        /** The number of days in the range, at least 1. */
        val lengthInDays: Long get() = ChronoUnit.DAYS.between(start, end) + 1

        override fun previous() = Custom(start.minusDays(lengthInDays), start.minusDays(1))
        override fun next() = Custom(end.plusDays(1), end.plusDays(lengthInDays))
    }

    companion object {
        /**
         * The period of [kind] that holds [date]. A week starts on [firstDayOfWeek]. For
         * [PeriodKind.CUSTOM], [custom] is kept when given; otherwise the one day [date].
         */
        fun containing(
            kind: PeriodKind,
            date: LocalDate,
            firstDayOfWeek: DayOfWeek,
            custom: Custom? = null,
        ): DatePeriod = when (kind) {
            PeriodKind.DAY -> Day(date)
            PeriodKind.WEEK -> Week(date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)))
            PeriodKind.MONTH -> Month(YearMonth.from(date))
            PeriodKind.YEAR -> Year(date.year)
            PeriodKind.ALL_TIME -> AllTime
            PeriodKind.CUSTOM -> custom ?: Custom(date, date)
        }

        /**
         * Rebuilds a period from its kind and bounds, as a navigation route carries it. `null`
         * when the bounds do not make a period of that kind (for example a "month" that does not
         * start on the 1st), so a damaged route never shows the wrong dates.
         */
        fun fromBounds(kind: PeriodKind, startEpochDay: Long?, endEpochDay: Long?): DatePeriod? {
            if (kind == PeriodKind.ALL_TIME) {
                return AllTime.takeIf { startEpochDay == null && endEpochDay == null }
            }
            if (startEpochDay == null || endEpochDay == null) return null
            if (startEpochDay !in EPOCH_DAY_RANGE || endEpochDay !in EPOCH_DAY_RANGE) return null
            val start = LocalDate.ofEpochDay(startEpochDay)
            val end = LocalDate.ofEpochDay(endEpochDay)
            if (end.isBefore(start)) return null
            val period: DatePeriod = when (kind) {
                PeriodKind.DAY -> Day(start)
                PeriodKind.WEEK -> Week(start)
                PeriodKind.MONTH -> Month(YearMonth.from(start))
                PeriodKind.YEAR -> Year(start.year)
                PeriodKind.CUSTOM -> Custom(start, end)
                PeriodKind.ALL_TIME -> return null
            }
            return period.takeIf { it.start == start && it.end == end }
        }

        /** Dates `LocalDate` can hold; anything else in a route is damaged. */
        private val EPOCH_DAY_RANGE = LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()
    }
}
