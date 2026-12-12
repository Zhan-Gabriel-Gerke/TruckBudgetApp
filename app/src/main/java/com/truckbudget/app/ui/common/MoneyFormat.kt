package com.truckbudget.app.ui.common

import android.content.res.Resources
import android.icu.util.Currency
import android.icu.util.ULocale
import com.truckbudget.app.R
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.MoneyParser
import java.math.BigDecimal
import java.math.BigInteger
import java.util.Locale

/**
 * Display helpers for money. Every value starts as `Long` minor units and is formatted by
 * [MoneyParser.format]; nothing here holds a fraction in floating point.
 */
object MoneyFormat {

    /** The typographic minus sign: as wide as a tabular figure, unlike the hyphen. */
    const val MINUS = "−"

    /** The arrow set before a transfer's amount. */
    const val ARROW = "→"

    /** [minor] formatted for [currencyCode] with no sign: `1,234.50`. */
    fun unsigned(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val formatted = MoneyParser.format(minor, currencyCode, locale)
        return if (minor < 0) formatted.trimStart('-', '−', '‎') else formatted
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
     * The currency's spoken name for TalkBack, plural-aware where the platform knows it
     * ("euros", "Japanese yen"); falls back to the code.
     */
    fun spokenCurrency(minor: Long, currencyCode: String, locale: Locale = Locale.getDefault()): String =
        runCatching {
            val oneUnit = BigInteger.TEN.pow(CurrencyScale.scaleOf(currencyCode)).toLong()
            val pluralCount = if (minor == oneUnit || minor == -oneUnit) "one" else "other"
            Currency.getInstance(currencyCode)
                .getName(ULocale.forLocale(locale), Currency.PLURAL_LONG_NAME, pluralCount, null)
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
