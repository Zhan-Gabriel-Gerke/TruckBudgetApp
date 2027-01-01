package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.DailyCategorySpend
import java.math.BigInteger

/** One category's part of a period's spending. All amounts are minor units of one currency. */
data class CategoryShare(
    val categoryId: Long,
    val categoryName: String,
    val categoryIconKey: String,
    val isCategoryArchived: Boolean,
    val totalMinor: Long,
    val entryCount: Int,
    /**
     * The share of the period's total in tenths of a percent (0..1000). The shares of a report
     * always add up to exactly 1000, so the percentages shown always add up to 100.0 %.
     */
    val shareTenths: Int,
    /** The category's budget for the month, when the period is a month and one is set. */
    val budgetLimitMinor: Long?,
) {
    val isOverBudget: Boolean get() = budgetLimitMinor != null && totalMinor > budgetLimitMinor

    /** How far spending passed the budget; 0 when it did not. */
    val overBudgetMinor: Long get() = if (isOverBudget) totalMinor - budgetLimitMinor!! else 0L

    /** Spent something, but less than the 0.1 % the share can show: read as "<0.1 %". */
    val isBelowShownPrecision: Boolean get() = totalMinor > 0 && shareTenths == 0
}

/** What was spent on one accounting day, every category together. */
data class DailyTotal(val epochDay: Long, val totalMinor: Long)

/** A period's spending in one currency: the categories (largest first) and the days. */
data class SpendingReport(
    val totalMinor: Long,
    val entryCount: Int,
    val categories: List<CategoryShare>,
    /** Days with spending only, oldest first. */
    val days: List<DailyTotal>,
) {
    val isEmpty: Boolean get() = categories.isEmpty()

    companion object {
        val EMPTY = SpendingReport(0L, 0, emptyList(), emptyList())
    }
}

/**
 * Folds the per-day, per-category rows of one query into a [SpendingReport]. Pure `Long`
 * arithmetic with overflow checks: a total that does not fit in a `Long` throws rather than
 * wrapping to a wrong figure.
 */
object SpendingReportCalculator {

    /** Tenths of a percent in a whole. */
    const val WHOLE_TENTHS = 1000

    /**
     * @throws ArithmeticException If a total does not fit in a `Long`.
     */
    fun build(rows: List<DailyCategorySpend>): SpendingReport {
        if (rows.isEmpty()) return SpendingReport.EMPTY
        val byCategory = LinkedHashMap<Long, CategoryAccumulator>()
        val byDay = java.util.TreeMap<Long, Long>()
        var total = 0L
        var entries = 0
        rows.forEach { row ->
            val category = byCategory.getOrPut(row.categoryId) { CategoryAccumulator(row) }
            category.totalMinor = Math.addExact(category.totalMinor, row.totalMinor)
            category.entryCount = Math.addExact(category.entryCount, row.entryCount)
            byDay[row.epochDay] = Math.addExact(byDay[row.epochDay] ?: 0L, row.totalMinor)
            total = Math.addExact(total, row.totalMinor)
            entries = Math.addExact(entries, row.entryCount)
        }
        val sorted = byCategory.values.sortedWith(
            compareByDescending<CategoryAccumulator> { it.totalMinor }
                .thenBy { it.first.categoryName.lowercase() }
                .thenBy { it.first.categoryId },
        )
        val shares = shareTenths(sorted.map { it.totalMinor }, total)
        return SpendingReport(
            totalMinor = total,
            entryCount = entries,
            categories = sorted.mapIndexed { index, item ->
                CategoryShare(
                    categoryId = item.first.categoryId,
                    categoryName = item.first.categoryName,
                    categoryIconKey = item.first.categoryIconKey,
                    isCategoryArchived = item.first.isCategoryArchived,
                    totalMinor = item.totalMinor,
                    entryCount = item.entryCount,
                    shareTenths = shares[index],
                    budgetLimitMinor = item.first.budgetLimitMinor,
                )
            },
            days = byDay.map { (day, minor) -> DailyTotal(day, minor) },
        )
    }

    /**
     * Each amount's share of [total] in tenths of a percent, by the largest-remainder method:
     * every share is first rounded down, then the tenths still missing from [WHOLE_TENTHS] go
     * one each to the largest remainders (the earlier item on a tie). Exact integer arithmetic,
     * so the shares add up to exactly [WHOLE_TENTHS] whenever [total] is positive.
     *
     * @param amounts Non-negative amounts whose sum is [total].
     */
    fun shareTenths(amounts: List<Long>, total: Long): IntArray {
        val result = IntArray(amounts.size)
        if (total <= 0L) return result
        val whole = BigInteger.valueOf(WHOLE_TENTHS.toLong())
        val divisor = BigInteger.valueOf(total)
        val remainders = ArrayList<Pair<Int, BigInteger>>(amounts.size)
        var assigned = 0
        amounts.forEachIndexed { index, amount ->
            val (quotient, remainder) = BigInteger.valueOf(amount).multiply(whole).divideAndRemainder(divisor)
            result[index] = quotient.toInt()
            assigned += result[index]
            remainders += index to remainder
        }
        remainders
            .sortedWith(compareByDescending<Pair<Int, BigInteger>> { it.second }.thenBy { it.first })
            .take(WHOLE_TENTHS - assigned)
            .forEach { (index, _) -> result[index] += 1 }
        return result
    }

    private class CategoryAccumulator(val first: DailyCategorySpend) {
        var totalMinor = 0L
        var entryCount = 0
    }
}
