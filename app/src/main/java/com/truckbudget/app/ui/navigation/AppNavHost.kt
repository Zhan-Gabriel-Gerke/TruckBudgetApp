package com.truckbudget.app.ui.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.truckbudget.app.R
import com.truckbudget.app.ui.accounts.AccountsRoute as AccountsDestination
import com.truckbudget.app.ui.budgets.BudgetsRoute as BudgetsDestination
import com.truckbudget.app.ui.ledger.LedgerRoute as LedgerDestination
import com.truckbudget.app.ui.settings.SettingsRoute as SettingsDestination
import com.truckbudget.app.ui.spending.CategoryTransactionsRoute as CategoryTransactionsDestination
import com.truckbudget.app.ui.spending.SpendingRoute as SpendingDestination
import com.truckbudget.app.domain.model.DatePeriod
import java.time.YearMonth
import com.truckbudget.app.ui.theme.Ledger
import kotlin.reflect.KClass

/**
 * The five top-level destinations. Each label is defined once and used everywhere. A page
 * reached from a tab ([childRouteClasses]) keeps that tab lit.
 */
internal enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: Any,
    val routeClass: KClass<*>,
    val childRouteClasses: List<KClass<*>> = emptyList(),
) {
    LEDGER(R.string.destination_ledger, Icons.AutoMirrored.Outlined.ReceiptLong, LedgerRoute, LedgerRoute::class),
    ACCOUNTS(R.string.destination_accounts, Icons.Outlined.AccountBalanceWallet, AccountsRoute(), AccountsRoute::class),
    BUDGETS(R.string.destination_budgets, Icons.Outlined.PieChart, BudgetsRoute, BudgetsRoute::class),
    SPENDING(
        R.string.destination_spending,
        Icons.Outlined.BarChart,
        SpendingRoute(),
        SpendingRoute::class,
        childRouteClasses = listOf(CategoryTransactionsRoute::class),
    ),
    SETTINGS(R.string.destination_settings, Icons.Outlined.Settings, SettingsRoute, SettingsRoute::class),
}

/**
 * Beside the rail there is no bottom bar, so nothing else keeps a page's FAB and snackbars clear
 * of the gesture or 3-button bar, a taskbar, or a cut-out on the far side. The rail has already
 * padded the start side, so that inset is consumed here and a page's top app bar does not pad a
 * left cut-out a second time. Pages still take the top (status bar) inset themselves.
 */
@Composable
internal fun Modifier.railPageInsets(): Modifier = this
    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))

/** Width from which the navigation bar becomes a navigation rail (Material's medium class). */
private val RailFromWidth = 600.dp

/**
 * App shell: a Material navigation bar on compact width (a rail from medium width up) and the
 * host for the five top-level destinations. Edge to edge: the bar and rail take the system bar
 * insets, each page's top app bar takes the status bar. System back pops to the ledger, then
 * leaves the app.
 */
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val density = LocalDensity.current
    val widthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val useRail = widthDp >= RailFromWidth

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!useRail) {
                AppNavigationBar(
                    isSelected = { currentDestination.isOn(it) },
                    onSelect = navController::navigateToTopLevel,
                )
            }
        },
    ) { innerPadding ->
        // Consumed, so a page that pads for the keyboard does not add the bar's height again.
        Row(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    windowInsets = WindowInsets.safeDrawing,
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationRailItem(
                            selected = currentDestination.isOn(destination),
                            onClick = { navController.navigateToTopLevel(destination) },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { NavLabel(stringResource(destination.labelRes)) },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        )
                    }
                }
            }
            NavHost(
                navController = navController,
                startDestination = LedgerRoute,
                modifier = Modifier
                    .weight(1f)
                    .then(if (useRail) Modifier.railPageInsets() else Modifier),
            ) {
                composable<LedgerRoute> {
                    LedgerDestination(
                        onOpenFirstAccount = {
                            navController.navigate(AccountsRoute(openEditor = true)) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable<AccountsRoute> { entry ->
                    AccountsDestination(openEditorOnStart = entry.toRoute<AccountsRoute>().openEditor)
                }
                composable<BudgetsRoute> {
                    BudgetsDestination(
                        onOpenFirstAccount = {
                            navController.navigate(AccountsRoute(openEditor = true)) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenSpending = navController::openSpendingFor,
                    )
                }
                composable<SpendingRoute> {
                    SpendingDestination(
                        onOpenCategory = navController::openCategoryTransactions,
                        onOpenFirstAccount = {
                            navController.navigate(AccountsRoute(openEditor = true)) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable<CategoryTransactionsRoute> {
                    CategoryTransactionsDestination(onBack = navController::closeCategoryTransactions)
                }
                composable<SettingsRoute> {
                    SettingsDestination()
                }
            }
        }
    }
}

/** The Material navigation bar, re-dressed in the ledger's tab and rule colours. */
@Composable
internal fun AppNavigationBar(
    isSelected: (TopLevelDestination) -> Boolean,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        TopLevelDestination.entries.forEach { destination ->
            NavigationBarItem(
                selected = isSelected(destination),
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { NavLabel(stringResource(destination.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = Ledger.colors.ruleStrong,
                ),
            )
        }
    }
}

/**
 * A destination label on one line. Five labels share a 360dp bar; at a large font scale the
 * longest ones ("Accounts", "Spending") would be cut, so the label shrinks to fit instead, as
 * figures do, and never grows past the theme's label size. It keeps the item's label style and
 * its selected or unselected colour.
 */
@Composable
private fun NavLabel(text: String) {
    val style = LocalTextStyle.current
    BasicText(
        text = text,
        style = style.merge(color = LocalContentColor.current),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            // In dp, so that the smallest size does not grow with the font scale.
            minFontSize = with(LocalDensity.current) { 9.dp.toSp() },
            maxFontSize = style.fontSize,
            stepSize = 0.25.sp,
        ),
    )
}

internal fun NavDestination?.isOn(destination: TopLevelDestination): Boolean =
    this?.hierarchy?.any { node ->
        node.hasRoute(destination.routeClass) || destination.childRouteClasses.any { node.hasRoute(it) }
    } == true

internal fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    // Reselecting a tab from a page inside it goes back to the tab's own page.
    val current = currentDestination
    if (current.isOn(destination) && current?.hasRoute(destination.routeClass) == false) {
        // Back to the tab's own page however deep (or doubled) the pages above it are.
        popBackStack(destination.routeClass, inclusive = false)
        return
    }
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Opens the Spending tab on [month] in [currencyCode] (the hand-off from Budgets). The tab's
 * saved page is cleared first: otherwise a later tap on the tab would restore its old period
 * and currency, because navigation keeps the first saved state of a tab until it is restored.
 */
internal fun NavHostController.openSpendingFor(month: YearMonth, currencyCode: String) {
    clearBackStack<SpendingRoute>()
    navigate(SpendingRoute(month = month.toString(), currencyCode = currencyCode)) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
    }
}

/** Opens the entries behind one category of the spending page, inside the Spending tab. */
internal fun NavHostController.openCategoryTransactions(categoryId: Long, currencyCode: String, period: DatePeriod) {
    navigate(
        CategoryTransactionsRoute(
            categoryId = categoryId,
            currencyCode = currencyCode,
            periodKind = period.kind.name,
            startEpochDay = period.startEpochDay,
            endEpochDay = period.endEpochDay,
        ),
    ) {
        // A quick double tap opens the page once.
        launchSingleTop = true
    }
}

/** Back from the entries of a category. A second quick tap finds no such page and does nothing. */
internal fun NavHostController.closeCategoryTransactions() {
    popBackStack<CategoryTransactionsRoute>(inclusive = true)
}
