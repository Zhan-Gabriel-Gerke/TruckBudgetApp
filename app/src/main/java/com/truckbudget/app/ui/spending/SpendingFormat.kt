package com.truckbudget.app.ui.spending

import android.text.format.DateFormat
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.service.BucketSize
import com.truckbudget.app.domain.service.TrendBucket
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formatting for the spending pages. Dates follow the locale's own patterns. */
internal object SpendingFormat {

    /**
     * The period as its head reads it: "Sat 12 Dec 2026", "7 – 13 Dec 2026", "December 2026",
     * "2026", or a range. `null` for all time, whose label is a string resource.
     */
    fun periodLabel(period: DatePeriod, locale: Locale): String? = when (period) {
        is DatePeriod.Day -> format(period.date, "EEEdMMMy", locale)
        is DatePeriod.Week -> range(period.firstDay, period.end, locale)
        is DatePeriod.Month -> format(period.month.atDay(1), "MMMMy", locale)
        is DatePeriod.Year -> format(period.start, "y", locale)
        is DatePeriod.Custom -> if (period.start == period.end) {
            format(period.start, "EEEdMMMy", locale)
        } else {
            range(period.start, period.end, locale)
        }
        DatePeriod.AllTime -> null
    }

    /** "7 Dec – 13 Dec 2026", with the start's year only when the years differ. */
    private fun range(start: LocalDate, end: LocalDate, locale: Locale): String {
        val from = format(start, if (start.year == end.year) "dMMM" else "dMMMy", locale)
        return "$from – ${format(end, "dMMMy", locale)}"
    }

    /**
     * A share in tenths of a percent as the locale writes a percentage with one decimal:
     * `42.3%`. A share too small to show reads `<0.1%`.
     */
    fun share(shareTenths: Int, isBelowShownPrecision: Boolean, locale: Locale): String {
        val format = NumberFormat.getPercentInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
        return if (isBelowShownPrecision) {
            "<" + format.format(BigDecimal.valueOf(1, 3))
        } else {
            format.format(BigDecimal.valueOf(shareTenths.toLong(), 3))
        }
    }

    /**
     * A trend column's axis label: weekdays across a week, day numbers across a month, the
     * week's first day, the month, or the year.
     */
    fun bucketLabel(bucket: TrendBucket, size: BucketSize, period: DatePeriod, locale: Locale): String = when (size) {
        BucketSize.DAY -> if (period is DatePeriod.Week) {
            format(bucket.start, "EEE", locale)
        } else {
            format(bucket.start, "d", locale)
        }
        BucketSize.WEEK -> format(bucket.start, "dMMM", locale)
        BucketSize.MONTH -> DateTimeFormatter.ofPattern("LLL", locale).format(bucket.start)
        BucketSize.YEAR -> format(bucket.start, "y", locale)
    }

    /** A trend column as TalkBack reads it: the full day, week, month or year. */
    fun bucketSpoken(bucket: TrendBucket, size: BucketSize, locale: Locale): String = when (size) {
        BucketSize.DAY -> format(bucket.start, "EEEEdMMMMy", locale)
        BucketSize.WEEK -> range(bucket.start, bucket.end, locale)
        BucketSize.MONTH -> format(bucket.start, "MMMMy", locale)
        BucketSize.YEAR -> format(bucket.start, "y", locale)
    }

    private fun format(date: LocalDate, skeleton: String, locale: Locale): String =
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}
