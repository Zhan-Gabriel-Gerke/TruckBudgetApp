package com.truckbudget.app.domain.service

/** What has been spent of one budget. All amounts are minor units. */
data class BudgetProgress(
    val spentMinor: Long,
    val limitMinor: Long,
    /** May be negative when the budget is exceeded. */
    val remainingMinor: Long,
    val isOverBudget: Boolean,
)

/** Computes budget progress from minor units. Pure Kotlin; it holds no fraction. */
object BudgetProgressCalculator {

    /**
     * Computes the progress of a budget.
     *
     * @param spentMinor Amount spent, in minor units. Negative values count as nothing spent.
     * @param limitMinor Budget limit in minor units, strictly greater than 0.
     */
    fun calculate(spentMinor: Long, limitMinor: Long): BudgetProgress {
        val spent = spentMinor.coerceAtLeast(0L)
        val remaining = limitMinor - spent
        return BudgetProgress(
            spentMinor = spent,
            limitMinor = limitMinor,
            remainingMinor = remaining,
            isOverBudget = spent > limitMinor,
        )
    }
}
