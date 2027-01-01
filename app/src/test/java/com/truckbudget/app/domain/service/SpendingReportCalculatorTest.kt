package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.DailyCategorySpend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendingReportCalculatorTest {

    private fun row(
        category: Long,
        day: Long,
        minor: Long,
        count: Int = 1,
        name: String = "C$category",
        limit: Long? = null,
    ) = DailyCategorySpend(category, name, "ic", false, day, minor, count, limit)

    @Test
    fun foldsDaysIntoCategories_largestFirst_withTotalsAndCounts() {
        val report = SpendingReportCalculator.build(
            listOf(
                row(1, 10, 100, 1), row(1, 11, 250, 2),
                row(2, 10, 500, 1),
                row(3, 12, 50, 3),
            ),
        )

        assertEquals(900L, report.totalMinor)
        assertEquals(7, report.entryCount)
        assertEquals(listOf(2L, 1L, 3L), report.categories.map { it.categoryId })
        assertEquals(listOf(500L, 350L, 50L), report.categories.map { it.totalMinor })
        assertEquals(listOf(1, 3, 3), report.categories.map { it.entryCount })
        assertEquals(listOf(10L to 600L, 11L to 250L, 12L to 50L), report.days.map { it.epochDay to it.totalMinor })
    }

    @Test
    fun equalTotals_areOrderedByName_thenId() {
        val report = SpendingReportCalculator.build(
            listOf(row(5, 1, 100, name = "beta"), row(4, 1, 100, name = "Alpha"), row(3, 1, 100, name = "beta")),
        )
        assertEquals(listOf(4L, 3L, 5L), report.categories.map { it.categoryId })
    }

    @Test
    fun noRows_isTheEmptyReport() {
        assertSame(SpendingReport.EMPTY, SpendingReportCalculator.build(emptyList()))
        assertTrue(SpendingReport.EMPTY.isEmpty)
    }

    @Test
    fun shares_alwaysAddUpToExactly100Percent() {
        // Thirds: 333.3 + 333.3 + 333.3 = 999.9 before the largest remainder is handed out.
        val thirds = SpendingReportCalculator.shareTenths(listOf(1, 1, 1), 3)
        assertEquals(1000, thirds.sum())
        assertEquals(listOf(334, 333, 333), thirds.toList())

        val uneven = listOf(1234L, 5678L, 91011L, 1L, 7L, 99L)
        assertEquals(1000, SpendingReportCalculator.shareTenths(uneven, uneven.sum()).sum())
    }

    @Test
    fun aSingleCategory_is100Percent() {
        val report = SpendingReportCalculator.build(listOf(row(1, 1, 42)))
        assertEquals(1000, report.categories.single().shareTenths)
    }

    @Test
    fun aShareBelowATenthOfAPercent_readsAsBelowPrecision_notAsZeroSpending() {
        val report = SpendingReportCalculator.build(listOf(row(1, 1, 1_000_000), row(2, 1, 1)))
        val tiny = report.categories.last()
        assertEquals(0, tiny.shareTenths)
        assertTrue(tiny.isBelowShownPrecision)
        assertFalse(report.categories.first().isBelowShownPrecision)
        assertEquals(1000, report.categories.sumOf { it.shareTenths })
    }

    @Test
    fun sharesStayExact_nearTheTopOfLong() {
        val big = Long.MAX_VALUE / 2
        val report = SpendingReportCalculator.build(listOf(row(1, 1, big), row(2, 1, big)))
        assertEquals(listOf(500, 500), report.categories.map { it.shareTenths })
        assertEquals(big * 2, report.totalMinor)
    }

    @Test
    fun aTotalPastLong_throws_insteadOfWrapping() {
        assertThrows(ArithmeticException::class.java) {
            SpendingReportCalculator.build(listOf(row(1, 1, Long.MAX_VALUE), row(2, 1, 1)))
        }
    }

    @Test
    fun overBudget_comesFromTheCategoryTotal_andItsLimit() {
        val report = SpendingReportCalculator.build(
            listOf(
                row(1, 1, 60, limit = 100), row(1, 2, 60, limit = 100),
                row(2, 1, 100, limit = 100),
                row(3, 1, 500),
            ),
        )
        val byId = report.categories.associateBy { it.categoryId }
        assertTrue(byId.getValue(1).isOverBudget)
        assertEquals(20L, byId.getValue(1).overBudgetMinor)
        // Exactly at the limit is not over.
        assertFalse(byId.getValue(2).isOverBudget)
        assertFalse(byId.getValue(3).isOverBudget)
        assertEquals(0L, byId.getValue(3).overBudgetMinor)
    }
}
