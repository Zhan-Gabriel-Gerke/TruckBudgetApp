package com.truckbudget.app.ui.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun spokenCurrency_followsTheLocalesPluralRules() {
        assertEquals("euro", MoneyFormat.spokenCurrency(1_00, "EUR", Locale.UK).lowercase())
        assertEquals("euros", MoneyFormat.spokenCurrency(2_00, "EUR", Locale.UK).lowercase())
        assertEquals("euros", MoneyFormat.spokenCurrency(-12_50, "EUR", Locale.UK).lowercase())

        // Polish has "few" (2-4) and "many" (5+), which "one"/"other" alone cannot reach.
        val polish = Locale.forLanguageTag("pl")
        val few = MoneyFormat.spokenCurrency(2_00, "PLN", polish)
        val many = MoneyFormat.spokenCurrency(5_00, "PLN", polish)
        assertNotEquals(few, many)
        assertEquals(few, MoneyFormat.spokenCurrency(3_00, "PLN", polish))
        assertEquals(many, MoneyFormat.spokenCurrency(11_00, "PLN", polish))
    }
}
