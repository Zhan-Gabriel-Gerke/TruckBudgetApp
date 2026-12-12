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
        "1.234" to MoneyParseError.MORE_THAN_TWO_DECIMALS,
        "0,001" to MoneyParseError.MORE_THAN_TWO_DECIMALS,
        // A comma is a decimal separator, never a grouping separator.
        "1,000" to MoneyParseError.MORE_THAN_TWO_DECIMALS,
        "12.500" to MoneyParseError.MORE_THAN_TWO_DECIMALS,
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
    fun format_rejectsUnknownCurrencies() {
        assertThrows(IllegalArgumentException::class.java) {
            MoneyParser.format(1, "ABC", Locale.US)
        }
    }

    private fun assertAllCases() {
        validInputs.forEach { (input, expected) ->
            assertEquals("input '$input'", MoneyParseResult.Parsed(expected), MoneyParser.parseMinor(input))
        }
        invalidInputs.forEach { (input, expected) ->
            assertEquals("input '$input'", MoneyParseResult.Invalid(expected), MoneyParser.parseMinor(input))
        }
    }
}
