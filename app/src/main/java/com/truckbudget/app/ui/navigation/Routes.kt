package com.truckbudget.app.ui.navigation

import kotlinx.serialization.Serializable

/** Start destination of the app. */
@Serializable
data object FeedRoute

@Serializable
data object AccountsRoute

@Serializable
data object BudgetsRoute

@Serializable
data object SettingsRoute
