package com.truckbudget.app.domain.service

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Why a user-entered amount could not be parsed. */
enum class MoneyParseError {
    /** The input is blank. */
    EMPTY,

    /** The input is not a plain decimal number. */
    NOT_A_NUMBER,

    /** The input has more decimal places than allowed: `min(2, currency scale)`. */
    MORE_THAN_TWO_DECIMALS,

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
     * The currency's scale is `Currency.getInstance(currencyCode).defaultFractionDigits`, or 2
     * when the currency has none (a negative value). The input may have at most `min(2, scale)`
     * decimals, so `JPY` (scale 0) accepts none and `KWD` (scale 3) accepts two. The value is
     * converted with `movePointRight(scale)`: `"12.5"` is `1250` in `EUR`, `12500` in `KWD`.
     *
     * Accepted form, after surrounding whitespace is trimmed: an optional `+` or `-` sign, then
     * ASCII digits with at most one decimal separator, which may be `.` or `,`. Either side of
     * the separator may be empty (`.5` and `12.` are accepted), but not both. Leading and
     * trailing zeros are allowed. Grouping separators, currency symbols, exponents and
     * whitespace inside the number are rejected. The result does not depend on the locale.
     *
     * @return [MoneyParseResult.Parsed], or [MoneyParseResult.Invalid] with the first error found;
     *   too many decimals for the currency is [MoneyParseError.MORE_THAN_TWO_DECIMALS].
     * @throws IllegalArgumentException If [currencyCode] is not an ISO 4217 code.
     */
    fun parseMinor(input: String, currencyCode: String): MoneyParseResult {
        val scale = scaleOf(currencyCode)
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return MoneyParseResult.Invalid(MoneyParseError.EMPTY)

        val match = PLAIN_NUMBER.matchEntire(trimmed)
            ?: return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        val (sign, integerDigits, fractionDigits) = match.destructured
        if (integerDigits.isEmpty() && fractionDigits.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        }
        if (fractionDigits.length > minOf(MAX_FRACTION_DIGITS, scale)) {
            return MoneyParseResult.Invalid(MoneyParseError.MORE_THAN_TWO_DECIMALS)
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
     * Formats [minor] minor units of [currencyCode] with the same scale [parseMinor] uses,
     * grouped for the default locale. The result is the number only, without a currency symbol,
     * so the caller places the code or symbol itself.
     *
     * @throws IllegalArgumentException If [currencyCode] is not an ISO 4217 code.
     */
    fun format(minor: Long, currencyCode: String): String =
        format(minor, currencyCode, Locale.getDefault(Locale.Category.FORMAT))

    /** As [format], with explicit [locale] symbols. */
    fun format(minor: Long, currencyCode: String, locale: Locale): String {
        val scale = scaleOf(currencyCode)
        val numberFormat = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = scale
            maximumFractionDigits = scale
        }
        return numberFormat.format(BigDecimal.valueOf(minor, scale))
    }

    /**
     * The number of minor-unit digits of [currencyCode]; 2 when the currency defines none.
     *
     * @throws IllegalArgumentException If [currencyCode] is not an ISO 4217 code.
     */
    fun scaleOf(currencyCode: String): Int {
        val digits = Currency.getInstance(currencyCode).defaultFractionDigits
        return if (digits < 0) DEFAULT_SCALE else digits
    }

    /** An optional sign, optional integer digits, and an optional `.` or `,` with digits. */
    private val PLAIN_NUMBER = Regex("""^([+-]?)([0-9]*)(?:[.,]([0-9]*))?$""")

    private const val MAX_FRACTION_DIGITS = 2
    private const val DEFAULT_SCALE = 2
}
