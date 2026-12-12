package com.truckbudget.app.ui.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Robolectric for `android.icu`, which the spoken currency names come from. */
@RunWith(RobolectricTestRunner::class)
class MoneyFormatTest {

    private val minusSigns = setOf('-', '−', '﹣', '－')

    private fun minusCount(text: String) = text.count { it in minusSigns }

    @Test
    fun signed_hasExactlyOneMinus_inEnglishAndArabic() {
        val locales = listOf(Locale.UK, Locale.forLanguageTag("ar"), Locale.forLanguageTag("ar-EG"))
        for (locale in locales) {
            val signed = MoneyFormat.signed(-12_50, "EUR", locale)
            assertEquals("$locale: $signed", 1, minusCount(signed))
            assertTrue("$locale: $signed", signed.startsWith(MoneyFormat.MINUS))

            val unsigned = MoneyFormat.unsigned(-12_50, "EUR", locale)
            assertEquals("$locale: $unsigned", 0, minusCount(unsigned))
            assertEquals(MoneyFormat.unsigned(12_50, "EUR", locale), unsigned)
            assertEquals(0, minusCount(MoneyFormat.signed(12_50, "EUR", locale)))
        }
    }

    @Test
    fun signed_readsTheSmallestLong() {
        assertEquals(
            "−92,233,720,368,547,758.08",
            MoneyFormat.signed(Long.MIN_VALUE, "EUR", Locale.UK),
        )
        assertEquals("92,233,720,368,547,758.08", MoneyFormat.unsigned(Long.MIN_VALUE, "EUR", Locale.UK))
        assertEquals("−9,223,372,036,854,775,808", MoneyFormat.signed(Long.MIN_VALUE, "JPY", Locale.UK))
    }

    @Test
    fun unsigned_keepsTheCurrencyScale() {
        assertEquals("1,234.50", MoneyFormat.unsigned(1_234_50, "EUR", Locale.UK))
        assertEquals("4,800", MoneyFormat.unsigned(-4_800, "JPY", Locale.UK))
    }

    @Test
    fun spokenAmount_inEnglish_followsTheWrittenFractionDigits() {
        // "1.00" has visible fraction digits, so CLDR's English rule says "other".
        assertEquals("1.00 euros", MoneyFormat.spokenAmount(1_00, "EUR", Locale.UK))
        assertEquals("12.50 euros", MoneyFormat.spokenAmount(-12_50, "EUR", Locale.UK))
    }

    @Test
    fun spokenAmount_inFrench_readsOnePointZeroZeroAsSingular() {
        val one = MoneyFormat.spokenAmount(1_00, "EUR", Locale.FRENCH)
        val two = MoneyFormat.spokenAmount(2_00, "EUR", Locale.FRENCH)
        // French takes "one" for 0 <= n < 2, fraction digits or not: "1,00 euro", "2,00 euros".
        assertTrue(one, one.startsWith("1,00"))
        assertTrue(one, one.endsWith("euro"))
        assertTrue(two, two.endsWith("euros"))
    }

    @Test
    fun spokenAmount_inPolish_reachesOneFewAndMany_forWholeCounts() {
        val polish = Locale.forLanguageTag("pl")
        fun name(minor: Long) = MoneyFormat.spokenAmount(minor, "JPY", polish).substringAfter(' ')
        val one = name(1)
        val few = name(2)
        val many = name(5)
        assertEquals(3, setOf(one, few, many).size)
        assertEquals(few, name(-3))
        assertEquals(many, name(11))
    }

    @Test
    fun spokenAmount_ofYen_hasNoFractionDigits() {
        val oneYen = MoneyFormat.spokenAmount(1, "JPY", Locale.UK)
        val manyYen = MoneyFormat.spokenAmount(4_800, "JPY", Locale.UK)
        assertTrue(oneYen, oneYen.startsWith("1 "))
        assertTrue(manyYen, manyYen.startsWith("4,800 "))
        assertTrue(manyYen, manyYen.contains("yen", ignoreCase = true))
    }

    @Test
    fun spokenAmount_usesTheAppScale_notIcuCurrencyData() {
        // IQD has scale 3 in the app's table; ICU's own data may say 0 or 3. What is read must
        // match what is shown.
        val spoken = MoneyFormat.spokenAmount(12_500, "IQD", Locale.UK)
        assertTrue(spoken, spoken.startsWith("12.500 "))
        val kwd = MoneyFormat.spokenAmount(1_250, "KWD", Locale.UK)
        assertTrue(kwd, kwd.startsWith("1.250 "))
    }

    @Test
    fun spokenAmount_ofTheSmallestLong_isStillSpoken() {
        assertEquals("92,233,720,368,547,758.08 euros", MoneyFormat.spokenAmount(Long.MIN_VALUE, "EUR", Locale.UK))
    }
}
