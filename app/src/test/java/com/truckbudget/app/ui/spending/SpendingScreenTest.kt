package com.truckbudget.app.ui.spending

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.ui.screenshot.ComposeHostActivityRule
import com.truckbudget.app.ui.screenshot.PHONE
import com.truckbudget.app.ui.screenshot.SyntheticFixtures
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SpendingScreenTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: SpendingUiState) = composeRule.setContent {
        BudgetTrackerTheme(themeMode = ThemeMode.LIGHT, reduceMotion = true) {
            SpendingScreen(state, SpendingActions(onExport = { calls += "export" }))
        }
    }

    private fun SpendingUiState.on(today: LocalDate) = copy(page = page!!.copy(today = today))

    private val trendNode get() = composeRule.onNodeWithContentDescription("Spending per day", substring = true)

    private fun trendText() =
        trendNode.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

    @Test
    fun theTrend_namesItsHighestDay_andDoesNotCountDaysToCome() {
        show(SyntheticFixtures.spendingMonth)

        composeRule.onNodeWithText("Highest: Wed 2 Dec, 150.00\u00a0EUR", useUnmergedTree = true).assertIsDisplayed()
        // Every day up to today, the 12th, had spending.
        assertEquals("Spending per day, December 2026. Highest: Wednesday, 2 December 2026, 150.00 euros.", trendText())
    }

    @Test
    fun theTrend_countsTheDaysWithoutSpending_withTheirUnit() {
        show(SyntheticFixtures.spendingMonth.on(LocalDate.of(2026, 12, 15)))
        assertEquals(
            "Spending per day, December 2026. Highest: Wednesday, 2 December 2026, 150.00 euros. 3 days without spending.",
            trendText(),
        )
    }

    @Test
    fun export_saysWhatTheFileHolds_beforeAskingWhere() {
        show(SyntheticFixtures.spendingMonth)
        val export = composeRule.onNodeWithContentDescription("Export this period as CSV")

        export.performClick()
        composeRule.onNodeWithText("every EUR entry of this period (December 2026)", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.runOnIdle { assertEquals(emptyList<String>(), calls) }

        export.performClick()
        composeRule.onNodeWithText("Choose a place").performClick()
        composeRule.runOnIdle { assertEquals(listOf("export"), calls) }
        composeRule.onNodeWithText("Choose a place").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rGB-w240dp-h780dp-xxhdpi")
    fun theChosenKind_isInView_andThePeriodIsReadOutWhenItChanges() {
        val page = SyntheticFixtures.spendingMonth.page!!
        show(SpendingUiState(isLoading = false, page = page.copy(period = DatePeriod.AllTime, trend = null)))

        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("All"))
            .assertIsDisplayed()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeRule.onNode(isPoliteLiveRegion and hasText("All time")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rGB-w411dp-h500dp-xxhdpi")
    fun scrollingBackToTheEdgeOfTheTabs_doesNotPullThePageToItsTop() {
        show(SyntheticFixtures.spendingMonth)
        val list = composeRule.onAllNodes(hasScrollToIndexAction())
            .filterToOne(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        list.performScrollToIndex(5)
        composeRule.onNodeWithText("Month").assertDoesNotExist()
        list.performScrollToIndex(1)

        // The last few pixels of the tabs come back into view, and stay just that.
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -12f) }
        composeRule.waitForIdle()

        val top = list.fetchSemanticsNode().positionInRoot.y
        val tab = composeRule.onNodeWithText("Month").fetchSemanticsNode().positionInRoot.y
        assertTrue("The tabs moved to $tab under the list's top $top", tab < top)
    }

    private val isPoliteLiveRegion =
        SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
}
