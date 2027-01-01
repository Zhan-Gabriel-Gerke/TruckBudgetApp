package com.truckbudget.app.domain.model

/**
 * What was spent on one expense category on one accounting day, in one currency. Transfers and
 * income are never part of it. The spending report is built from these rows, all read in one
 * query, so the category totals, the overall total and the trend always agree with each other.
 */
data class DailyCategorySpend(
    val categoryId: Long,
    val categoryName: String,
    val categoryIconKey: String,
    val isCategoryArchived: Boolean,
    val epochDay: Long,
    /** Greater than 0, in minor units. */
    val totalMinor: Long,
    /** How many expenses make up [totalMinor]. */
    val entryCount: Int,
    /**
     * The category's budget limit for the month and currency, when the query was asked about a
     * month and the category has a budget in it; `null` otherwise.
     */
    val budgetLimitMinor: Long?,
)
