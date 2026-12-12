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
    fun spokenCurrency_withMinorUnits_isAlwaysTheOtherForm() {
        // Shown as "1.00", which CLDR treats as "other": "1.00 euros".
        assertEquals("euros", MoneyFormat.spokenCurrency(1_00, "EUR", Locale.UK).lowercase())
        assertEquals("euros", MoneyFormat.spokenCurrency(2_00, "EUR", Locale.UK).lowercase())
        assertEquals("euros", MoneyFormat.spokenCurrency(-12_50, "EUR", Locale.UK).lowercase())
        val polish = Locale.forLanguageTag("pl")
        assertEquals(
            MoneyFormat.spokenCurrency(2_00, "PLN", polish),
            MoneyFormat.spokenCurrency(5_00, "PLN", polish),
        )
    }

    @Test
    fun spokenCurrency_withoutMinorUnits_followsTheLocalesPluralRules() {
        // Polish: one (1), few (2-4), many (5+); "one"/"other" alone cannot reach "few".
        val polish = Locale.forLanguageTag("pl")
        val one = MoneyFormat.spokenCurrency(1, "JPY", polish)
        val few = MoneyFormat.spokenCurrency(2, "JPY", polish)
        val many = MoneyFormat.spokenCurrency(5, "JPY", polish)
        assertEquals(3, setOf(one, few, many).size)
        assertEquals(few, MoneyFormat.spokenCurrency(-3, "JPY", polish))
        assertEquals(many, MoneyFormat.spokenCurrency(11, "JPY", polish))
        // The smallest Long still gets a spoken name (ICU picks "other" that far out), not the
        // code a failure would fall back to.
        val huge = MoneyFormat.spokenCurrency(Long.MIN_VALUE, "JPY", polish)
        assertTrue(huge, huge != "JPY" && huge in setOf(one, few, many, MoneyFormat.spokenCurrency(Long.MAX_VALUE, "JPY", polish)))
    }
}
