package com.truckbudget.app.ui.ledger

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.screenshot.ComposeHostActivityRule
import com.truckbudget.app.ui.screenshot.SyntheticFixtures
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LedgerSearchPanelTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val field get() = composeRule.onNode(hasSetTextAction())

    @Test
    fun typedLetters_survivePageStateThatArrivesLate_andClearEmptiesTheField() {
        val open = SyntheticFixtures.ledgerSearchEmpty
        var state by mutableStateOf(open.withQuery(""))
        var sent = LedgerSearchForm()
        composeRule.setContent {
            BudgetTrackerTheme(themeMode = ThemeMode.LIGHT, reduceMotion = true) {
                LedgerScreen(
                    state = state,
                    ruleInId = null,
                    onRuleInFinished = {},
                    onAddEntry = {},
                    onEntryClick = {},
                    onOpenFirstAccount = {},
                    snackbarHostState = SnackbarHostState(),
                    searchActions = LedgerSearchActions(onChange = { sent = it(sent) }),
                )
            }
        }

        field.performTextInput("bak")
        // The page catches up with the first letter only, while more are typed.
        composeRule.runOnIdle { state = open.withQuery("b") }
        field.performTextInput("ery")

        field.assertTextContains("bakery")
        assertEquals("bakery", composeRule.runOnIdle { sent.query })

        composeRule.onNodeWithText("Clear").performClick()
        // At once, and still after the page catches up.
        field.assert(hasEditableText(""))
        composeRule.runOnIdle { state = open.withQuery("") }
        field.assert(hasEditableText(""))
        assertEquals(LedgerSearchForm(), composeRule.runOnIdle { sent })
    }

    private fun hasEditableText(text: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))

    private fun LedgerUiState.withQuery(query: String) =
        copy(search = search!!.copy(form = LedgerSearchForm(query = query)))
}
