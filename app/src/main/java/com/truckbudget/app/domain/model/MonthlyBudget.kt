package com.truckbudget.app.domain.model

/**
 * A monthly spending limit for one expense category.
 *
 * @property id 0 while the budget is not saved yet; never stored.
 * @property categoryId Must reference an [CategoryType.EXPENSE] category.
 * @property yearMonth Month in the form `YYYY-MM`, for example `2026-12`.
 * @property currencyCode ISO 4217 code of the accounts whose expenses count.
 * @property limitMinor Monthly limit in minor units, strictly greater than 0.
 */
data class MonthlyBudget(
    val id: Long = 0,
    val categoryId: Long,
    val yearMonth: String,
    val currencyCode: String,
    val limitMinor: Long,
)
