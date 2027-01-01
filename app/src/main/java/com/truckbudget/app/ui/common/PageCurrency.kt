package com.truckbudget.app.ui.common

import com.truckbudget.app.domain.model.Account

/**
 * The currency a report page (Budgets, Spending) opens on: the settings' default currency if an
 * active account holds it, otherwise the currency most active accounts use (the oldest account's
 * on a tie). `null` when there are no active accounts.
 */
internal fun defaultPageCurrency(active: List<Account>, preferred: String): String? {
    if (active.isEmpty()) return null
    if (active.any { it.currencyCode == preferred }) return preferred
    val counts = active.groupingBy { it.currencyCode }.eachCount()
    val most = counts.values.max()
    return active.first { counts.getValue(it.currencyCode) == most }.currencyCode
}
