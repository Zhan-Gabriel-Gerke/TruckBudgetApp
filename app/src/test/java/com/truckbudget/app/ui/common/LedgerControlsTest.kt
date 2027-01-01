package com.truckbudget.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.ledger.LedgerFilterSlip
import com.truckbudget.app.ui.screenshot.ComposeHostActivityRule
import com.truckbudget.app.ui.screenshot.PHONE
import com.truckbudget.app.ui.screenshot.SyntheticFixtures
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.TransactionSlip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What TalkBack and a finger get from the controls the pages share. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class LedgerControlsTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun show(reduceMotion: Boolean = true, content: @Composable () -> Unit) = composeRule.setContent {
        BudgetTrackerTheme(themeMode = ThemeMode.LIGHT, reduceMotion = reduceMotion, content = content)
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun aRollingFigure_readsLeftToRight_onARightToLeftPage() {
        show(reduceMotion = false) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                RollingFigures("123", TextStyle.Default, Color.Black)
            }
        }

        val lefts = listOf("1", "2", "3").map {
            composeRule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        }
        assertEquals(lefts.sorted(), lefts)
        assertEquals(3, lefts.distinct().size)
    }

    @Test
    fun tabsToPickOneFrom_areRadioButtons_andFilters_areCheckboxes_allWithAFullTouchTarget() {
        show {
            Column {
                RuledTabRow { RuledTab(selected = true, onClick = {}, label = "Month") }
                LedgerFilterSlip(SyntheticFixtures.ledgerSearch.search!!, onChange = {})
            }
        }

        composeRule.onNodeWithText("Month").assert(hasRole(Role.RadioButton)).assertHeightIsAtLeast(40.dp)
        composeRule.onNode(hasText("Month")).fetchSemanticsNode().let { node ->
            assertEquals(48f, node.touchBoundsInRoot.height / composeRule.density.density, 0.5f)
        }
        composeRule.onNodeWithText("Income").assert(hasRole(Role.Checkbox))
        composeRule.onNodeWithText("Groceries").assert(hasRole(Role.Checkbox))
    }

    @Test
    fun aRuleInCalledOffHalfway_leavesTheRowFullyDrawn() {
        var play by mutableStateOf(true)
        var progress = 0f
        composeRule.mainClock.autoAdvance = false
        show(reduceMotion = false) { progress = rememberRuleInProgress(play) {}.value }
        composeRule.mainClock.advanceTimeBy(RULE_IN_MILLIS / 4L)
        composeRule.runOnUiThread { assertTrue("$progress", progress > 0f && progress < 1f) }

        composeRule.runOnUiThread { play = false }
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.runOnUiThread { assertEquals(1f, progress, 0f) }
    }

    @Test
    fun anAmountThatCannotBeRead_isAnErrorOfItsField() {
        show {
            Column { TransactionSlip(SyntheticFixtures.sheetError, SlipActions(), autoFocusAmount = false) }
        }

        composeRule.onNode(hasSetTextAction() and hasText("12.345"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    }
}
