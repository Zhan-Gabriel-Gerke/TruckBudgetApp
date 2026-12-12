package com.truckbudget.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.truckbudget.app.R

private enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: Any,
) {
    FEED(
        labelRes = R.string.destination_feed,
        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
        route = FeedRoute,
    ),
    ACCOUNTS(
        labelRes = R.string.destination_accounts,
        icon = Icons.Outlined.AccountBalanceWallet,
        route = AccountsRoute,
    ),
    BUDGETS(
        labelRes = R.string.destination_budgets,
        icon = Icons.Outlined.PieChart,
        route = BudgetsRoute,
    ),
    SETTINGS(
        labelRes = R.string.destination_settings,
        icon = Icons.Outlined.Settings,
        route = SettingsRoute,
    ),
}

/** App shell: a bottom bar and a host for the four top-level destinations. */
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentDestination.isTopLevelDestination(destination),
                        onClick = { navController.navigateToTopLevel(destination) },
                        icon = {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(destination.labelRes)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = FeedRoute,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<FeedRoute> {
                PlaceholderDestination(title = stringResource(R.string.destination_feed))
            }
            composable<AccountsRoute> {
                PlaceholderDestination(title = stringResource(R.string.destination_accounts))
            }
            composable<BudgetsRoute> {
                PlaceholderDestination(title = stringResource(R.string.destination_budgets))
            }
            composable<SettingsRoute> {
                PlaceholderDestination(title = stringResource(R.string.destination_settings))
            }
        }
    }
}

@Composable
private fun PlaceholderDestination(title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * A top-level route has no arguments, so Navigation uses the serializer name of the route class
 * as its route string.
 */
private fun NavDestination?.isTopLevelDestination(destination: TopLevelDestination): Boolean {
    val current = this ?: return false
    val routeName = when (destination.route) {
        FeedRoute -> FeedRoute.serializer().descriptor.serialName
        AccountsRoute -> AccountsRoute.serializer().descriptor.serialName
        BudgetsRoute -> BudgetsRoute.serializer().descriptor.serialName
        SettingsRoute -> SettingsRoute.serializer().descriptor.serialName
        else -> return false
    }
    return current.route == routeName
}

private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
