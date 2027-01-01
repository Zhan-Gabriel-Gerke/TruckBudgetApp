package com.truckbudget.app.ui.ledger

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.screenshot.ComposeHostActivityRule
import com.truckbudget.app.ui.screenshot.PHONE
import com.truckbudget.app.ui.screenshot.SyntheticFixtures
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class RecurringRowsTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var state by mutableStateOf(SyntheticFixtures.ledgerDue)
    private val calls = mutableListOf<String>()

    private fun show() = composeRule.setContent {
        BudgetTrackerTheme(themeMode = ThemeMode.LIGHT, reduceMotion = true) {
            LedgerScreen(
                state = state,
                ruleInId = null,
                onRuleInFinished = {},
                onAddEntry = {},
                onEntryClick = {},
                onOpenFirstAccount = {},
                snackbarHostState = SnackbarHostState(),
                recurringActions = RecurringActions(
                    onWriteIn = { id, day -> calls += "write $id $day" },
                    onChange = { id, day -> calls += "change $id $day" },
                    onSkip = { id, day -> calls += "skip $id $day" },
                    onStop = { id -> calls += "stop $id" },
                ),
            )
        }
    }

    @Test
    fun theDueButtons_nameTheirEntry_andPassItsDate() {
        show()
        val (first, second) = state.due

        composeRule.onNodeWithContentDescription("Write in $UTILITY").performClick()
        // The next line has slid under the finger: the second half of a double tap does nothing.
        composeRule.onNodeWithContentDescription("Write in $TRANSFER").performClick()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        composeRule.onNodeWithContentDescription("Skip $TRANSFER").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf("write ${first.id} ${first.nextEpochDay}", "skip ${second.id} ${second.nextEpochDay}"), calls)
        }
    }

    @Test
    fun tappingTheEntry_opensItToBeChanged_andSoDoesWriteIn_forATransferBetweenCurrencies() {
        val (first, second) = SyntheticFixtures.ledgerDue.due
        val abroad = second.copy(entry = second.entry.copy(targetCurrencyCode = "USD", targetAmountMinor = 27_00))
        state = state.copy(due = listOf(first, abroad))
        show()

        composeRule.onNode(hasClickAction() and hasContentDescription("Electricity", substring = true) and hasContentDescription("Due", substring = true))
            .performClick()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        composeRule.onNodeWithContentDescription("Write in $TRANSFER").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf("change ${first.id} ${first.nextEpochDay}", "change ${abroad.id} ${abroad.nextEpochDay}"), calls)
        }
    }

    @Test
    fun anEntryThatComesDue_whileTheLedgerIsAtTheTop_comesIntoView() {
        state = SyntheticFixtures.ledger
        show()
        composeRule.onNodeWithContentDescription("Write in $UTILITY").assertDoesNotExist()

        composeRule.runOnIdle { state = SyntheticFixtures.ledgerDue }

        composeRule.onNodeWithContentDescription("Due").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Write in $UTILITY").assertIsDisplayed()
    }

    @Test
    fun theSlip_listsEveryRepeatingEntry_andClosesForGoodWhenTheLastOneStops() {
        show()
        composeRule.onNodeWithContentDescription("Repeating entries").performClick()
        composeRule.onNodeWithContentDescription("Stop repeating $SALARY").performScrollTo().performClick()
        composeRule.onNodeWithText("Salary · 2,450.00 EUR · Every month").assertExists()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), calls) }
        composeRule.onNodeWithContentDescription("Stop repeating $SALARY").performClick()
        composeRule.onNodeWithText("Stop").performClick()
        composeRule.runOnIdle { assertEquals(listOf("stop 3"), calls) }

        composeRule.runOnIdle { state = SyntheticFixtures.ledger }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription("Repeating entries").fetchSemanticsNodes().let { assertEquals(0, it.size) }

        // Another entry set to repeat later does not bring the slip back.
        composeRule.runOnIdle { state = SyntheticFixtures.ledgerDue }
        composeRule.onNodeWithText("Done").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Repeating entries").assertIsDisplayed()
    }

    private companion object {
        const val UTILITY = "Utility bills, Electricity, 64.20 euros"
        const val TRANSFER = "Transfer → Holiday fund, 25.00 euros"
        const val SALARY = "Salary, 2,450.00 euros"
    }
}
