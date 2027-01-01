package com.truckbudget.app.domain.service

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

/** Why a user-entered amount could not be parsed. */
enum class MoneyParseError {
    /** The input is blank. */
    EMPTY,

    /** The input is not a plain decimal number. */
    NOT_A_NUMBER,

    /**
     * The input has more than two decimal digits as typed (so `"1,000"` and `"1.000"`, which
     * may mean a thousand, are never read as one unit), or more significant decimals than
     * `min(2, scale)` allows, where scale is [CurrencyScale.scaleOf] the currency. Within the
     * two typed digits, trailing zeros do not count.
     */
    TOO_MANY_DECIMALS,

    /** The amount does not fit in a `Long`. */
    OUT_OF_RANGE,
}

/** The outcome of [MoneyParser.parseMinor]. */
sealed interface MoneyParseResult {
    /** The amount in minor units. */
    data class Parsed(val minor: Long) : MoneyParseResult

    /** The amount was rejected; [error] says why. */
    data class Invalid(val error: MoneyParseError) : MoneyParseResult
}

/**
 * Parses and formats money as `Long` minor units. No `Float` or `Double` is ever involved.
 *
 * Parsing does not depend on the device locale, so the same input always gives the same result.
 */
object MoneyParser {

    /**
     * Parses [input] into minor units of [currencyCode].
     *
     * The scale is the app's fixed [CurrencyScale.scaleOf] the currency. At most two decimal
     * digits may be typed (the specification's limit; a third digit could be a grouping
     * separator, so `"1,000"` is rejected rather than read as one unit). Trailing zeros of those
     * digits are then dropped, and what remains may have at most `min(2, scale)` decimals, so
     * `JPY` (scale 0) accepts `"1000.0"` but not `"12.5"`. The value is converted with
     * `movePointRight(scale)`: `"12.5"` is `1250` in `EUR` and `12500` in `KWD`.
     *
     * Accepted form, after surrounding whitespace is trimmed: an optional `+` or `-` sign, then
     * ASCII digits with at most one decimal separator, which may be `.` or `,`. Either side of
     * the separator may be empty (`.5` and `12.` are accepted), but not both. Leading zeros
     * are allowed. Grouping separators, currency symbols, exponents and
     * whitespace inside the number are rejected. The result does not depend on the locale.
     *
     * @return [MoneyParseResult.Parsed], or [MoneyParseResult.Invalid] with the first error found;
     *   too many decimals for the currency is [MoneyParseError.TOO_MANY_DECIMALS].
     * @throws IllegalArgumentException If [currencyCode] is not a supported currency code.
     */
    fun parseMinor(input: String, currencyCode: String): MoneyParseResult {
        val scale = CurrencyScale.scaleOf(currencyCode)
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return MoneyParseResult.Invalid(MoneyParseError.EMPTY)

        val match = PLAIN_NUMBER.matchEntire(trimmed)
            ?: return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        val (sign, integerDigits, rawFractionDigits) = match.destructured
        if (integerDigits.isEmpty() && rawFractionDigits.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        }
        val fractionDigits = rawFractionDigits.trimEnd('0')
        if (rawFractionDigits.length > MAX_FRACTION_DIGITS ||
            fractionDigits.length > minOf(MAX_FRACTION_DIGITS, scale)
        ) {
            return MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS)
        }

        val value = BigDecimal(
            "$sign${integerDigits.ifEmpty { "0" }}.${fractionDigits.ifEmpty { "0" }}",
        )
        return try {
            MoneyParseResult.Parsed(value.movePointRight(scale).longValueExact())
        } catch (_: ArithmeticException) {
            MoneyParseResult.Invalid(MoneyParseError.OUT_OF_RANGE)
        }
    }

    /**
     * Reads [input] as an amount that belongs to no currency yet, such as a search bound: the
     * same plain numbers [parseMinor] accepts, with at most two decimals and never below zero.
     *
     * @return The amount in whole currency units, or `null` when [input] is not such a number.
     */
    fun parseBound(input: String): BigDecimal? {
        val match = PLAIN_NUMBER.matchEntire(input.trim()) ?: return null
        val (sign, integerDigits, fractionDigits) = match.destructured
        if (integerDigits.isEmpty() && fractionDigits.isEmpty()) return null
        if (sign == "-" || fractionDigits.length > MAX_FRACTION_DIGITS) return null
        return BigDecimal("${integerDigits.ifEmpty { "0" }}.${fractionDigits.ifEmpty { "0" }}")
    }

    /**
     * Formats [minor] minor units of [currencyCode] with the same scale [parseMinor] uses,
     * grouped for the default locale. The result is the number only, without a currency symbol,
     * so the caller places the code or symbol itself.
     *
     * @throws IllegalArgumentException If [currencyCode] is not a supported currency code.
     */
    fun format(minor: Long, currencyCode: String): String =
        format(minor, currencyCode, Locale.getDefault(Locale.Category.FORMAT))

    /** As [format], with explicit [locale] symbols. */
    fun format(minor: Long, currencyCode: String, locale: Locale): String {
        val scale = CurrencyScale.scaleOf(currencyCode)
        val numberFormat = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = scale
            maximumFractionDigits = scale
        }
        return numberFormat.format(BigDecimal.valueOf(minor, scale))
    }

    /** An optional sign, optional integer digits, and an optional `.` or `,` with digits. */
    private val PLAIN_NUMBER = Regex("""^([+-]?)([0-9]*)(?:[.,]([0-9]*))?$""")

    private const val MAX_FRACTION_DIGITS = 2
}
