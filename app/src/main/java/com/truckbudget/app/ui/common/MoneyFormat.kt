package com.truckbudget.app.ui.common

import android.content.res.Resources
import android.icu.text.PluralRules
import android.icu.util.Currency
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
     * The currency's spoken name for TalkBack, in the plural form CLDR picks for the number as
     * shown. A currency with minor units is always shown with fraction digits ("1.00"), and CLDR
     * gives such numbers the "other" form ("1.00 euros"). A currency without them is shown as a
     * whole count, whose form the locale's rules pick ("1 yen", Polish "2 jeny", "5 jenów").
     * Falls back to the code.
     */
    fun spokenCurrency(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String =
        runCatching {
            val uLocale = ULocale.forLocale(locale)
            val pluralCount = if (CurrencyScale.scaleOf(currencyCode) > 0) {
                PluralRules.KEYWORD_OTHER
            } else {
                // A plural key only, never money: API 26's PluralRules takes a double, and a
                // whole-unit count converts exactly up to 2^53 (beyond that every locale says
                // "other" or "many" anyway). BigDecimal keeps Long.MIN_VALUE's size intact.
                PluralRules.forLocale(uLocale).select(BigDecimal.valueOf(minor).abs().toDouble())
            }
            Currency.getInstance(currencyCode)
                .getName(uLocale, Currency.PLURAL_LONG_NAME, pluralCount, null)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: currencyCode

    /** "minus 12.50 euros" or "12.50 euros", read from the sign of [minor]. */
    fun spokenSigned(resources: Resources, minor: Long, currencyCode: String): String {
        val number = unsigned(minor, currencyCode)
        val currency = spokenCurrency(minor, currencyCode)
        return if (minor < 0) {
            resources.getString(R.string.a11y_amount_negative, number, currency)
        } else {
            resources.getString(R.string.a11y_amount_positive, number, currency)
        }
    }
}
