package com.truckbudget.app.ui.common

import android.content.res.Resources
import android.icu.text.MeasureFormat
import android.icu.util.Currency
import android.icu.util.CurrencyAmount
import android.icu.util.ULocale
import com.truckbudget.app.R
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.MoneyParser
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

/**
 * Display helpers for money. Every value starts as `Long` minor units and is formatted with the
 * same number format as [MoneyParser.format]; nothing here holds or sums money in floating point.
 */
object MoneyFormat {

    /** The typographic minus sign: as wide as a tabular figure, unlike the hyphen. */
    const val MINUS = "−"

    /** The arrow set before a transfer's amount. */
    const val ARROW = "→"

    /**
     * The size of [minor] formatted for [currencyCode], with no sign: `1,234.50`. The absolute
     * value is taken before formatting (as a [BigDecimal], so [Long.MIN_VALUE] is safe), so no
     * locale's minus sign or bidi mark ever reaches the string.
     */
    fun unsigned(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val scale = CurrencyScale.scaleOf(currencyCode)
        val numberFormat = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = scale
            maximumFractionDigits = scale
        }
        return numberFormat.format(BigDecimal.valueOf(minor, scale).abs())
    }

    /**
     * The size of [minor] for a chart axis: the fraction digits only when they are not all zero,
     * so round ticks stay short: `250`, `1,200`, `12.50`. Same grouping as [unsigned].
     */
    fun axis(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val scale = CurrencyScale.scaleOf(currencyCode)
        val value = BigDecimal.valueOf(minor, scale).abs()
        val whole = value.stripTrailingZeros().scale() <= 0
        val numberFormat = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = if (whole) 0 else scale
            maximumFractionDigits = scale
        }
        return numberFormat.format(value)
    }

    /** [minor] with a typographic minus when negative and no sign otherwise: `−1,234.50`. */
    fun signed(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val number = unsigned(minor, currencyCode, locale)
        return if (minor < 0) MINUS + number else number
    }

    /**
     * [minor] as a plain decimal for an input field, with no grouping and a `.` separator, so
     * that [MoneyParser.parseMinor] reads it back unchanged: `1234.50`.
     */
    fun editable(minor: Long, currencyCode: String): String =
        BigDecimal.valueOf(minor, CurrencyScale.scaleOf(currencyCode)).toPlainString()

    /**
     * The size of [minor] as TalkBack should read it, with the currency in the plural form CLDR
     * picks for the number as written: "12.50 euros", "1.00 euros", French "1,00 euro", Polish
     * "2 jeny" / "5 jenów". ICU's [MeasureFormat] does all of it from a [BigDecimal], visible
     * fraction digits included, so no floating point is involved. When ICU's fraction digits for
     * the currency differ from the app's [CurrencyScale] (for example RSD, IQD), the number is
     * formatted at the app's scale and paired with ICU's plural currency name, so TalkBack never
     * reads different decimals from the screen. The sign is left to
     * [spokenSigned]. Falls back to the written number and the code if ICU cannot name the
     * currency.
     */
    fun spokenAmount(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String =
        runCatching {
            val scale = CurrencyScale.scaleOf(currencyCode)
            val currency = Currency.getInstance(currencyCode)
            // ICU always reapplies its own fraction digits to a currency amount. Where they differ
            // from the app's table (for example IQD), use the fallback below so TalkBack reads the
            // same decimals the screen shows.
            val uLocale = ULocale.forLocale(locale)
            if (currency.defaultFractionDigits == scale) {
                val amount = BigDecimal.valueOf(minor, scale).abs()
                MeasureFormat.getInstance(uLocale, MeasureFormat.FormatWidth.WIDE)
                    .format(CurrencyAmount(amount, currency))
            } else {
                // The number as the screen shows it, with the currency's plural name ("Serbian
                // dinars"). A number with visible fraction digits takes "other" in most locales.
                val name = currency.getName(uLocale, Currency.PLURAL_LONG_NAME, "other", null)
                "${unsigned(minor, currencyCode, locale)} $name"
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "${unsigned(minor, currencyCode, locale)} $currencyCode"

    /** "minus 12.50 euros" or "12.50 euros", read from the sign of [minor]. */
    fun spokenSigned(resources: Resources, minor: Long, currencyCode: String): String {
        val amount = spokenAmount(minor, currencyCode, resources.configuration.locales[0])
        return if (minor < 0) resources.getString(R.string.a11y_amount_negative, amount) else amount
    }
}
