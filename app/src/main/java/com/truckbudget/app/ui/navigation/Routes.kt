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
