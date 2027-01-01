package com.truckbudget.app.ui.navigation

import kotlinx.serialization.Serializable

/** Start destination: the ledger page. */
@Serializable
data object LedgerRoute

/** @property openEditor Open the new-account form on arrival (from the ledger's empty state). */
@Serializable
data class AccountsRoute(val openEditor: Boolean = false)

@Serializable
data object BudgetsRoute

@Serializable
data object SettingsRoute

/**
 * The spending page. With [month] (`YYYY-MM`) and [currencyCode], it opens on that month and
 * currency (the hand-off from Budgets); without them, on the current month in the default
 * currency.
 */
@Serializable
data class SpendingRoute(val month: String? = null, val currencyCode: String? = null)

/**
 * One category's expenses in one currency over one period: the spending drill-down.
 * [periodKind] is a [com.truckbudget.app.domain.model.PeriodKind] name. The bounds are epoch
 * days, both inclusive; both are `null` for all time, whose range is open.
 */
@Serializable
data class CategoryTransactionsRoute(
    val categoryId: Long,
    val currencyCode: String,
    val periodKind: String,
    val startEpochDay: Long? = null,
    val endEpochDay: Long? = null,
)
