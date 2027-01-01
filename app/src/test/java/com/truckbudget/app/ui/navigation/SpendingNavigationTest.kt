package com.truckbudget.app.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.ui.screenshot.ComposeHostActivityRule
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The navigation the spending feature adds, on a real NavHost with the app's routes and the
 * app's own navigation functions: the hand-off from Budgets, tab state, and the drill-down.
 */
@RunWith(RobolectricTestRunner::class)
class SpendingNavigationTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var nav: NavHostController
    private var isLocked by mutableStateOf(false)

    @Before
    fun setUp() {
        composeRule.setContent {
            // As in MainActivity: the controller is kept above the lock.
            nav = rememberNavController()
            if (!isLocked) NavHost(nav, startDestination = LedgerRoute) {
                composable<LedgerRoute> { Text("ledger") }
                composable<AccountsRoute> { Text("accounts") }
                composable<BudgetsRoute> { Text("budgets") }
                composable<SpendingRoute> { Text("spending") }
                composable<CategoryTransactionsRoute> { Text("category") }
                composable<SettingsRoute> { Text("settings") }
            }
        }
        composeRule.waitForIdle()
    }

    private fun onNav(action: NavHostController.() -> Unit) {
        composeRule.runOnIdle { nav.action() }
        composeRule.waitForIdle()
    }

    private val current get() = nav.currentBackStackEntry!!

    @Test
    fun handOff_opensThatMonthAndCurrency_evenWhenTheTabHasSavedState_andKeepsItOnReturn() {
        // The Spending tab has been used: its page is saved with its own state.
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        val oldEntry = current
        assertEquals(SpendingRoute(), oldEntry.toRoute<SpendingRoute>())
        oldEntry.savedStateHandle["marker"] = "old"
        onNav { navigateToTopLevel(TopLevelDestination.BUDGETS) }

        onNav { openSpendingFor(YearMonth.of(2026, 11), "USD") }

        val handedOff = current
        assertEquals(SpendingRoute(month = "2026-11", currencyCode = "USD"), handedOff.toRoute<SpendingRoute>())
        assertNotEquals(oldEntry.id, handedOff.id)
        assertNull(handedOff.savedStateHandle.get<String>("marker"))
        assertTrue(handedOff.destination.isOn(TopLevelDestination.SPENDING))
        handedOff.savedStateHandle["marker"] = "new"

        // Away and back by the tab: the handed-off page comes back, not the older saved one.
        onNav { navigateToTopLevel(TopLevelDestination.LEDGER) }
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        assertEquals(SpendingRoute(month = "2026-11", currencyCode = "USD"), current.toRoute<SpendingRoute>())
        assertEquals("new", current.savedStateHandle.get<String>("marker"))
    }

    @Test
    fun handOff_twice_alwaysShowsTheLatestMonth() {
        onNav { navigateToTopLevel(TopLevelDestination.BUDGETS) }
        onNav { openSpendingFor(YearMonth.of(2026, 10), "EUR") }
        onNav { navigateToTopLevel(TopLevelDestination.BUDGETS) }
        onNav { openSpendingFor(YearMonth.of(2026, 12), "JPY") }

        assertEquals(SpendingRoute("2026-12", "JPY"), current.toRoute<SpendingRoute>())
        onNav { navigateToTopLevel(TopLevelDestination.SETTINGS) }
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        assertEquals(SpendingRoute("2026-12", "JPY"), current.toRoute<SpendingRoute>())
    }

    @Test
    fun lockingAndUnlocking_returnsToTheSamePage_withNothingOfItOnScreenMeanwhile() {
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        onNav { openCategoryTransactions(7, "EUR", DatePeriod.AllTime) }
        val before = current.id

        composeRule.runOnIdle { isLocked = true }
        composeRule.onNodeWithText("category").assertDoesNotExist()
        composeRule.runOnIdle { isLocked = false }

        composeRule.onNodeWithText("category").assertExists()
        assertEquals(before, current.id)
        onNav { closeCategoryTransactions() }
        composeRule.onNodeWithText("spending").assertExists()
    }

    @Test
    fun aDoubleTapOnBack_leavesTheDrillDownOnly() {
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        onNav { openCategoryTransactions(7, "EUR", DatePeriod.AllTime) }

        onNav {
            closeCategoryTransactions()
            closeCategoryTransactions()
        }

        assertEquals(SpendingRoute(), current.toRoute<SpendingRoute>())
    }

    @Test
    fun drillDown_carriesOpenBoundsForAllTime_andBoundedPeriods_andKeepsTheTabLit() {
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }

        onNav { openCategoryTransactions(7, "EUR", DatePeriod.AllTime) }
        val allTime = current.toRoute<CategoryTransactionsRoute>()
        assertEquals(CategoryTransactionsRoute(7, "EUR", PeriodKind.ALL_TIME.name, null, null), allTime)
        assertEquals(DatePeriod.AllTime, DatePeriod.fromBounds(PeriodKind.ALL_TIME, allTime.startEpochDay, allTime.endEpochDay))
        assertTrue(current.destination.isOn(TopLevelDestination.SPENDING))

        // Reselecting the tab from the drill-down goes back to the spending page.
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        assertEquals(SpendingRoute(), current.toRoute<SpendingRoute>())

        // A double tap opens the drill-down once; the tab still returns in one step.
        onNav {
            openCategoryTransactions(7, "EUR", DatePeriod.AllTime)
            openCategoryTransactions(7, "EUR", DatePeriod.AllTime)
        }
        onNav { popBackStack() }
        assertEquals(SpendingRoute(), current.toRoute<SpendingRoute>())
        onNav { openCategoryTransactions(7, "EUR", DatePeriod.AllTime) }
        onNav { navigateToTopLevel(TopLevelDestination.SPENDING) }
        assertEquals(SpendingRoute(), current.toRoute<SpendingRoute>())

        val month = DatePeriod.Month(YearMonth.of(2026, 12))
        onNav { openCategoryTransactions(1, "USD", month) }
        val bounded = current.toRoute<CategoryTransactionsRoute>()
        assertEquals(month, DatePeriod.fromBounds(PeriodKind.MONTH, bounded.startEpochDay, bounded.endEpochDay))
    }
}
