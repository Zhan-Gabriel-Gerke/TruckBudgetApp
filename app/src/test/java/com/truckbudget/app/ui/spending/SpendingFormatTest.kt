package com.truckbudget.app.ui.spending

import com.truckbudget.app.domain.model.DatePeriod
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpendingFormatTest {

    @Test
    fun share_isALocalePercentWithOneDecimal_andTinySharesReadBelowPrecision() {
        assertEquals("42.3%", SpendingFormat.share(423, false, Locale.UK))
        assertEquals("100.0%", SpendingFormat.share(1000, false, Locale.UK))
        assertEquals("0.0%", SpendingFormat.share(0, false, Locale.UK))
        assertEquals("<0.1%", SpendingFormat.share(0, true, Locale.UK))
        // German writes a decimal comma and a space before the sign.
        assertEquals("42,3\u00a0%", SpendingFormat.share(423, false, Locale.GERMANY))
    }

    @Test
    fun periodLabels() {
        val uk = Locale.UK
        assertEquals("December 2026", SpendingFormat.periodLabel(DatePeriod.Month(YearMonth.of(2026, 12)), uk))
        assertEquals("2026", SpendingFormat.periodLabel(DatePeriod.Year(2026), uk))
        assertEquals("7 Dec – 13 Dec 2026", SpendingFormat.periodLabel(DatePeriod.Week(LocalDate.of(2026, 12, 7)), uk))
        assertEquals(
            "28 Dec 2026 – 3 Jan 2027",
            SpendingFormat.periodLabel(DatePeriod.Week(LocalDate.of(2026, 12, 28)), uk),
        )
        assertNull(SpendingFormat.periodLabel(DatePeriod.AllTime, uk))
    }
}
