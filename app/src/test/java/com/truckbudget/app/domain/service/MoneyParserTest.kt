package com.truckbudget.app.domain.service

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Pure JVM tests: no Android, no Robolectric. */
class MoneyParserTest {

    private val validInputs = listOf(
        "0" to 0L,
        "12" to 12_00L,
        "12.5" to 12_50L,
        "12,5" to 12_50L,
        "12.50" to 12_50L,
        "12,50" to 12_50L,
        "0.01" to 1L,
        "0,99" to 99L,
        ".5" to 50L,
        ",05" to 5L,
        "12." to 12_00L,
        "12," to 12_00L,
        "007.10" to 7_10L,
        "+3" to 3_00L,
        "-3.25" to -3_25L,
        "-0" to 0L,
        "  7 " to 7_00L,
        "\t\n42,42\n" to 42_42L,
        "1234567.89" to 123_456_789L,
        // A trailing zero within the two typed decimals is fine.
        "12.50" to 12_50L,
        "0,10" to 10L,
        "92233720368547758.07" to Long.MAX_VALUE,
        "-92233720368547758.08" to Long.MIN_VALUE,
    )

    private val invalidInputs = listOf(
        "" to MoneyParseError.EMPTY,
        "   " to MoneyParseError.EMPTY,
        "\n\t" to MoneyParseError.EMPTY,
        "abc" to MoneyParseError.NOT_A_NUMBER,
        "." to MoneyParseError.NOT_A_NUMBER,
        "," to MoneyParseError.NOT_A_NUMBER,
        "-" to MoneyParseError.NOT_A_NUMBER,
        "+" to MoneyParseError.NOT_A_NUMBER,
        "-." to MoneyParseError.NOT_A_NUMBER,
        "+-1" to MoneyParseError.NOT_A_NUMBER,
        "--1" to MoneyParseError.NOT_A_NUMBER,
        "1-" to MoneyParseError.NOT_A_NUMBER,
        "1.2.3" to MoneyParseError.NOT_A_NUMBER,
        "1,000.00" to MoneyParseError.NOT_A_NUMBER,
        "1.000,00" to MoneyParseError.NOT_A_NUMBER,
        "1 000" to MoneyParseError.NOT_A_NUMBER,
        "1e3" to MoneyParseError.NOT_A_NUMBER,
        "\$5" to MoneyParseError.NOT_A_NUMBER,
        "5€" to MoneyParseError.NOT_A_NUMBER,
        "NaN" to MoneyParseError.NOT_A_NUMBER,
        "Infinity" to MoneyParseError.NOT_A_NUMBER,
        "0x10" to MoneyParseError.NOT_A_NUMBER,
        "١٢" to MoneyParseError.NOT_A_NUMBER, // Arabic-Indic digits
        "１２" to MoneyParseError.NOT_A_NUMBER, // full-width digits
        "1.234" to MoneyParseError.TOO_MANY_DECIMALS,
        "0,001" to MoneyParseError.TOO_MANY_DECIMALS,
        "12.5001" to MoneyParseError.TOO_MANY_DECIMALS,
        "0.0010" to MoneyParseError.TOO_MANY_DECIMALS,
        // More than two typed decimals is rejected even when they are zeros, because a third
        // digit may be a grouping separator ("1,000" could mean a thousand).
        "1,000" to MoneyParseError.TOO_MANY_DECIMALS,
        "1.000" to MoneyParseError.TOO_MANY_DECIMALS,
        "12.500" to MoneyParseError.TOO_MANY_DECIMALS,
        "92233720368547758.08" to MoneyParseError.OUT_OF_RANGE,
        "-92233720368547758.09" to MoneyParseError.OUT_OF_RANGE,
        "99999999999999999999" to MoneyParseError.OUT_OF_RANGE,
    )

    @Test
    fun validInputs_parseToMinorUnits() {
        assertAllCases()
    }

    @Test
    fun parsing_doesNotDependOnTheDefaultLocale() {
        val original = Locale.getDefault()
        val originalFormat = Locale.getDefault(Locale.Category.FORMAT)
        try {
            listOf(
                Locale.GERMANY,
                Locale.FRANCE,
                Locale.forLanguageTag("ar-EG"),
                Locale.forLanguageTag("hi-IN-u-nu-deva"),
                Locale.forLanguageTag("tr-TR"),
                Locale.forLanguageTag("ru-RU"),
            ).forEach { locale ->
                Locale.setDefault(locale)
                assertAllCases()
            }
        } finally {
            Locale.setDefault(original)
            Locale.setDefault(Locale.Category.FORMAT, originalFormat)
        }
    }

    @Test
    fun format_usesTheCurrencyScaleAndTheGivenLocale() {
        assertEquals("12.50", MoneyParser.format(1_250, "EUR", Locale.US))
        assertEquals("1,234.56", MoneyParser.format(123_456, "USD", Locale.US))
        assertEquals("1.234,56", MoneyParser.format(123_456, "EUR", Locale.GERMANY))
        assertEquals("-0.05", MoneyParser.format(-5, "EUR", Locale.US))
        assertEquals("1,250", MoneyParser.format(1_250, "JPY", Locale.US))
    }

    @Test
    fun usd_usesTwoDecimals() {
        assertEquals(MoneyParseResult.Parsed(12_34L), MoneyParser.parseMinor("12.34", "USD"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("1.234", "USD"))
    }

    @Test
    fun jpy_hasScaleZeroAndAcceptsNoDecimals() {
        assertEquals(0, CurrencyScale.scaleOf("JPY"))
        assertEquals(MoneyParseResult.Parsed(1_250L), MoneyParser.parseMinor("1250", "JPY"))
        assertEquals(MoneyParseResult.Parsed(1_250L), MoneyParser.parseMinor("1250.", "JPY"))
        assertEquals(MoneyParseResult.Parsed(-7L), MoneyParser.parseMinor("-007", "JPY"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("12.5", "JPY"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("12,05", "JPY"))
        // Trailing zeros are dropped before the decimal count.
        assertEquals(MoneyParseResult.Parsed(1_000L), MoneyParser.parseMinor("1000.0", "JPY"))
        assertEquals(MoneyParseResult.Parsed(12L), MoneyParser.parseMinor("12,00", "JPY"))
        assertEquals(MoneyParseResult.Parsed(Long.MAX_VALUE), MoneyParser.parseMinor(Long.MAX_VALUE.toString(), "JPY"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.OUT_OF_RANGE), MoneyParser.parseMinor("9223372036854775808", "JPY"))
    }

    @Test
    fun kwd_hasScaleThreeButAcceptsAtMostTwoDecimals() {
        assertEquals(3, CurrencyScale.scaleOf("KWD"))
        assertEquals(MoneyParseResult.Parsed(12_500L), MoneyParser.parseMinor("12.5", "KWD"))
        assertEquals(MoneyParseResult.Parsed(12_340L), MoneyParser.parseMinor("12,34", "KWD"))
        assertEquals(MoneyParseResult.Parsed(1_000L), MoneyParser.parseMinor("1", "KWD"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("1.234", "KWD"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("1.250", "KWD"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.OUT_OF_RANGE), MoneyParser.parseMinor("92233720368547758.07", "KWD"))
    }

    @Test
    fun currencyWithoutFractionDigits_usesScaleTwo() {
        // XXX ("no currency") reports -1 default fraction digits.
        assertEquals(2, CurrencyScale.scaleOf("XXX"))
        assertEquals(MoneyParseResult.Parsed(1_50L), MoneyParser.parseMinor("1.5", "XXX"))
        assertEquals("1.50", MoneyParser.format(150, "XXX", Locale.US))
    }

    @Test
    fun eur_rejectsAThirdTypedDecimalEvenIfZero() {
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_DECIMALS), MoneyParser.parseMinor("12.500", "EUR"))
    }

    @Test
    fun iqd_usesTheAppScaleOfThreeNotThePlatformValue() {
        assertEquals(MoneyParseResult.Parsed(12_500L), MoneyParser.parseMinor("12.5", "IQD"))
        assertEquals("12.500", MoneyParser.format(12_500, "IQD", Locale.US))
        assertEquals("12.50", MoneyParser.format(1_250, "RSD", Locale.US))
        assertEquals("12.50", MoneyParser.format(1_250, "LBP", Locale.US))
    }

    @Test
    fun format_usesTheSameScaleAsParsing() {
        assertEquals("12.500", MoneyParser.format(12_500, "KWD", Locale.US))
        assertEquals("1,250", MoneyParser.format(1_250, "JPY", Locale.US))
        listOf("EUR" to "12.34", "JPY" to "1234", "KWD" to "12.34").forEach { (code, input) ->
            val minor = (MoneyParser.parseMinor(input, code) as MoneyParseResult.Parsed).minor
            val formatted = MoneyParser.format(minor, code, Locale.ROOT).replace(",", "")
            assertEquals("$code $input", 0, java.math.BigDecimal(input).compareTo(java.math.BigDecimal(formatted)))
        }
    }

    @Test
    fun parse_rejectsUnknownCurrencies() {
        assertThrows(IllegalArgumentException::class.java) { MoneyParser.parseMinor("1", "ABC") }
    }

    @Test
    fun format_rejectsUnknownCurrencies() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyParser.format(1, "ABC", Locale.US)
        }
    }

    private fun assertAllCases() {
        validInputs.forEach { (input, expected) ->
            assertEquals("input '$input'", MoneyParseResult.Parsed(expected), MoneyParser.parseMinor(input, "EUR"))
        }
        invalidInputs.forEach { (input, expected) ->
            assertEquals("input '$input'", MoneyParseResult.Invalid(expected), MoneyParser.parseMinor(input, "EUR"))
        }
    }
}
