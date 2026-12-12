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

    /** The input has more than two decimal places. */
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
     * Parses [input] into minor units (two fraction digits: `"12.5"` is `1250`).
     *
     * Accepted form, after surrounding whitespace is trimmed: an optional `+` or `-` sign, then
     * ASCII digits with at most one decimal separator, which may be `.` or `,`, followed by at
     * most two digits. Either side of the separator may be empty (`.5` and `12.` are accepted),
     * but not both. Leading and trailing zeros are allowed. Grouping separators, currency
     * symbols, exponents and whitespace inside the number are rejected.
     *
     * @return [MoneyParseResult.Parsed], or [MoneyParseResult.Invalid] with the first error found.
     */
    fun parseMinor(input: String): MoneyParseResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return MoneyParseResult.Invalid(MoneyParseError.EMPTY)

        val match = PLAIN_NUMBER.matchEntire(trimmed)
            ?: return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        val (sign, integerDigits, fractionDigits) = match.destructured
        if (integerDigits.isEmpty() && fractionDigits.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.NOT_A_NUMBER)
        }
        if (fractionDigits.length > MAX_FRACTION_DIGITS) {
            return MoneyParseResult.Invalid(MoneyParseError.MORE_THAN_TWO_DECIMALS)
        }

        val value = BigDecimal(
            "$sign${integerDigits.ifEmpty { "0" }}.${fractionDigits.ifEmpty { "0" }}",
        )
        return try {
            MoneyParseResult.Parsed(value.movePointRight(MAX_FRACTION_DIGITS).longValueExact())
        } catch (_: ArithmeticException) {
            MoneyParseResult.Invalid(MoneyParseError.OUT_OF_RANGE)
        }
    }

    /**
     * Formats [minor] minor units of [currencyCode] with that currency's default number of
     * fraction digits, grouped for the default locale. The result is the number only, without a
     * currency symbol, so the caller places the code or symbol itself.
     *
     * @throws IllegalArgumentException If [currencyCode] is not an ISO 4217 code.
     */
    fun format(minor: Long, currencyCode: String): String =
        format(minor, currencyCode, Locale.getDefault(Locale.Category.FORMAT))

    /** As [format], with explicit [locale] symbols. */
    fun format(minor: Long, currencyCode: String, locale: Locale): String {
        val scale = Currency.getInstance(currencyCode)
            .defaultFractionDigits
            .coerceAtLeast(0)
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
