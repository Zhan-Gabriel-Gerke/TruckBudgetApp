package com.truckbudget.app.ui.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertAny
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.accounts.AccountsActions
import com.truckbudget.app.ui.accounts.AccountsScreen
import com.truckbudget.app.ui.budgets.BudgetEditorState
import com.truckbudget.app.ui.budgets.BudgetSlip
import com.truckbudget.app.ui.budgets.BudgetSlipActions
import com.truckbudget.app.ui.budgets.BudgetSlipSave
import com.truckbudget.app.ui.budgets.BudgetsActions
import com.truckbudget.app.ui.budgets.BudgetsScreen
import com.truckbudget.app.ui.budgets.BudgetsUiState
import com.truckbudget.app.ui.ledger.LedgerFilterSlip
import com.truckbudget.app.ui.ledger.LedgerFilterSlipShow
import com.truckbudget.app.ui.ledger.LedgerScreen
import com.truckbudget.app.ui.ledger.LedgerUiState
import com.truckbudget.app.ui.ledger.RepeatingSlip
import com.truckbudget.app.ui.ledger.RepeatingSlipDone
import com.truckbudget.app.ui.navigation.TopLevelDestination
import com.truckbudget.app.ui.security.AppLockError
import com.truckbudget.app.ui.security.AppLockScreen
import com.truckbudget.app.ui.security.AppLockUiState
import com.truckbudget.app.ui.settings.SettingsActions
import com.truckbudget.app.ui.settings.SettingsScreen
import com.truckbudget.app.ui.settings.SettingsUiState
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.TransactionSheetUiState
import com.truckbudget.app.ui.transaction.TransactionSlip
import com.truckbudget.app.ui.transaction.TransactionSlipSave
import com.truckbudget.app.ui.common.RangePickerDialog
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import com.truckbudget.app.ui.spending.CategoryTransactionsScreen
import com.truckbudget.app.ui.spending.SpendingActions
import com.truckbudget.app.ui.spending.SpendingScreen
import com.truckbudget.app.ui.spending.SpendingUiState
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Design-review renders of the core UI with [SyntheticFixtures]. Recorded into
 * `<repo>/.impeccable/review/` by `./gradlew recordRoborazziDebug`; a plain
 * `testDebugUnitTest` still composes every screen but writes no image.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class ScreenshotTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Before
    fun fixLocale() {
        Locale.setDefault(Locale.UK)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    private fun ledger(state: LedgerUiState, file: String, themeMode: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f) {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.LEDGER, themeMode, fontScale) {
                LedgerScreen(
                    state = state,
                    ruleInId = null,
                    onRuleInFinished = {},
                    onAddEntry = {},
                    onEntryClick = {},
                    onOpenFirstAccount = {},
                    snackbarHostState = rememberSnackbarHost(),
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    private fun sheet(state: TransactionSheetUiState, file: String) {
        composeRule.setContent {
            PhoneFrame(
                selected = TopLevelDestination.LEDGER,
                overlay = {
                    SlipOverlay(footer = { TransactionSlipSave(state, onSave = {}) }) {
                        TransactionSlip(state = state, actions = SlipActions(), autoFocusAmount = false)
                    }
                },
            ) {
                LedgerScreen(
                    state = SyntheticFixtures.ledger,
                    ruleInId = null,
                    onRuleInFinished = {},
                    onAddEntry = {},
                    onEntryClick = {},
                    onOpenFirstAccount = {},
                    snackbarHostState = rememberSnackbarHost(),
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    @Test
    fun ledgerLight() = ledger(SyntheticFixtures.ledger, "phone-ledger-light.png")

    @Test
    fun ledgerDark() = ledger(SyntheticFixtures.ledger, "phone-ledger-dark.png", ThemeMode.DARK)

    @Test
    fun ledgerFontScale130() = ledger(SyntheticFixtures.ledger, "phone-ledger-font130.png", fontScale = 1.3f)

    @Test
    fun ledgerEmpty() = ledger(SyntheticFixtures.ledgerNoAccounts, "phone-ledger-empty.png")

    @Test
    fun ledgerSearch() = ledger(SyntheticFixtures.ledgerSearch, "phone-ledger-search.png")

    @Test
    fun ledgerSearchFontScale130() =
        ledger(SyntheticFixtures.ledgerSearch, "phone-ledger-search-font130.png", ThemeMode.DARK, fontScale = 1.3f)

    @Test
    fun ledgerSearchEmpty() = ledger(SyntheticFixtures.ledgerSearchEmpty, "phone-ledger-search-empty.png")

    @Test
    fun ledgerDue() = ledger(SyntheticFixtures.ledgerDue, "phone-ledger-due.png")

    @Test
    fun ledgerDueFontScale130() =
        ledger(SyntheticFixtures.ledgerDue, "phone-ledger-due-font130.png", ThemeMode.DARK, fontScale = 1.3f)

    @Test
    fun ledgerRepeating() {
        val state = SyntheticFixtures.ledgerDue
        composeRule.setContent {
            PhoneFrame(
                selected = TopLevelDestination.LEDGER,
                overlay = {
                    SlipOverlay(footer = { RepeatingSlipDone(onDone = {}) }) {
                        RepeatingSlip(state.repeating, state.currentYear, onStop = {})
                    }
                },
            ) {
                LedgerScreen(state, null, {}, {}, {}, {}, rememberSnackbarHost())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("phone-ledger-repeating.png"))
    }

    @Test
    fun ledgerFilters() {
        val state = SyntheticFixtures.ledgerSearch
        val search = state.search!!
        composeRule.setContent {
            PhoneFrame(
                selected = TopLevelDestination.LEDGER,
                overlay = {
                    SlipOverlay(footer = { LedgerFilterSlipShow(search.resultCount, onShow = {}) }) {
                        LedgerFilterSlip(search, onChange = {})
                    }
                },
            ) {
                LedgerScreen(state, null, {}, {}, {}, {}, rememberSnackbarHost())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("phone-ledger-filters.png"))
    }

    @Test
    fun accounts() {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.ACCOUNTS) {
                AccountsScreen(
                    state = SyntheticFixtures.accountsPage,
                    actions = AccountsActions(),
                    snackbarHostState = rememberSnackbarHost(),
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("phone-accounts.png"))
    }

    @Test
    fun sheetExpense() = sheet(SyntheticFixtures.sheetExpense, "phone-sheet-expense.png")

    @Test
    fun sheetRepeating() = sheet(SyntheticFixtures.sheetRepeat, "phone-sheet-repeat.png")

    @Test
    fun sheetTransferBetweenCurrencies() = sheet(SyntheticFixtures.sheetTransferFx, "phone-sheet-transfer-fx.png")

    @Test
    fun sheetDue() = sheet(SyntheticFixtures.sheetDue, "phone-sheet-due.png")

    @Test
    fun sheetInvalidAmount() = sheet(SyntheticFixtures.sheetError, "phone-sheet-error.png")

    private fun budgets(
        state: BudgetsUiState,
        file: String,
        themeMode: ThemeMode = ThemeMode.LIGHT,
        fontScale: Float = 1f,
        sheet: BudgetEditorState? = null,
    ) {
        composeRule.setContent {
            PhoneFrame(
                selected = TopLevelDestination.BUDGETS,
                themeMode = themeMode,
                fontScale = fontScale,
                overlay = sheet?.let { editor ->
                    {
                        SlipOverlay(footer = { BudgetSlipSave(editor, onSave = {}) }) {
                            BudgetSlip(editor, BudgetSlipActions(), autoFocusLimit = false)
                        }
                    }
                },
            ) {
                BudgetsScreen(state = state, actions = BudgetsActions(), snackbarHostState = rememberSnackbarHost())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    @Test
    fun budgetsLight() = budgets(SyntheticFixtures.budgets, "phone-budgets-light.png")

    @Test
    fun budgetsDark() = budgets(SyntheticFixtures.budgets, "phone-budgets-dark.png", ThemeMode.DARK)

    @Test
    fun budgetsOverLight() = budgets(SyntheticFixtures.budgetsOver, "phone-budgets-over-light.png")

    @Test
    fun budgetsOverDark() = budgets(SyntheticFixtures.budgetsOver, "phone-budgets-over-dark.png", ThemeMode.DARK)

    @Test
    fun budgetsNoLimits() = budgets(SyntheticFixtures.budgetsNoLimits, "phone-budgets-empty-light.png")

    @Test
    fun budgetsNoLimitsDark() = budgets(SyntheticFixtures.budgetsNoLimits, "phone-budgets-empty-dark.png", ThemeMode.DARK)

    @Test
    fun budgetsNoAccounts() = budgets(SyntheticFixtures.budgetsNoAccounts, "phone-budgets-no-accounts.png")

    @Test
    fun budgetsArchivedHistory() = budgets(SyntheticFixtures.budgetsArchived, "phone-budgets-archived-history.png")

    @Test
    fun budgetsFontScale130() = budgets(SyntheticFixtures.budgets, "phone-budgets-font130.png", fontScale = 1.3f)

    @Test
    fun budgetSheetNew() =
        budgets(SyntheticFixtures.budgets, "phone-budget-sheet.png", sheet = SyntheticFixtures.budgetSheetNew)

    @Test
    fun budgetSheetError() =
        budgets(SyntheticFixtures.budgets, "phone-budget-sheet-error.png", sheet = SyntheticFixtures.budgetSheetError)

    @Test
    fun budgetRowsKeepTheirTalkBackEditAction() {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.BUDGETS) {
                BudgetsScreen(SyntheticFixtures.budgets, BudgetsActions(), rememberSnackbarHost())
            }
        }

        composeRule.onAllNodes(hasClickAction()).assertAny(
            hasContentDescription("Groceries, spent", substring = true),
        )
    }

    private fun settings(
        state: SettingsUiState,
        file: String,
        themeMode: ThemeMode = ThemeMode.LIGHT,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.SETTINGS, themeMode, fontScale) {
                SettingsScreen(state = state, actions = SettingsActions())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    @Test
    fun settingsLight() = settings(SyntheticFixtures.settings, "phone-settings-light.png")

    @Test
    fun settingsDark() = settings(SyntheticFixtures.settings, "phone-settings-dark.png", ThemeMode.DARK)

    @Test
    fun settingsFontScale130() =
        settings(SyntheticFixtures.settings, "phone-settings-font130.png", fontScale = 1.3f)

    @Test
    fun settingsImportSuccess() =
        settings(SyntheticFixtures.settingsImportSuccess, "phone-settings-import-success.png")

    @Test
    fun settingsImportBusy() =
        settings(SyntheticFixtures.settingsImportBusy, "phone-settings-import-busy.png")

    @Test
    fun settingsBiometricUnavailable() =
        settings(SyntheticFixtures.settingsBiometricUnavailable, "phone-settings-biometric-unavailable.png")

    @Test
    fun settingsImportError() =
        settings(SyntheticFixtures.settingsImportError, "phone-settings-import-error.png")

    private fun appLock(error: AppLockError?, file: String, themeMode: ThemeMode = ThemeMode.LIGHT) {
        composeRule.setContent {
            BudgetTrackerTheme(themeMode = themeMode, reduceMotion = true) {
                AppLockScreen(
                    state = AppLockUiState(isReady = true, isLocked = true, error = error),
                    onUnlock = {},
                    onOpenSecuritySettings = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    @Test
    fun appLockLight() = appLock(null, "phone-app-lock-light.png")

    @Test
    fun appLockDark() = appLock(null, "phone-app-lock-dark.png", ThemeMode.DARK)

    @Test
    fun appLockUnavailable() = appLock(AppLockError.UNAVAILABLE, "phone-app-lock-unavailable.png")

    @Test
    fun budgetsCopyOffer() = budgets(SyntheticFixtures.budgetsCopyOffer, "phone-budgets-copy-offer.png")

    private fun spending(
        state: SpendingUiState,
        file: String,
        themeMode: ThemeMode = ThemeMode.LIGHT,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.SPENDING, themeMode, fontScale) {
                SpendingScreen(state = state, actions = SpendingActions())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile(file))
    }

    @Test
    fun spendingMonthLight() = spending(SyntheticFixtures.spendingMonth, "phone-spending-month-light.png")

    @Test
    fun spendingMonthDark() = spending(SyntheticFixtures.spendingMonth, "phone-spending-month-dark.png", ThemeMode.DARK)

    @Test
    fun spendingMonthFontScale130() =
        spending(SyntheticFixtures.spendingMonth, "phone-spending-month-font130.png", fontScale = 1.3f)

    @Test
    fun spendingWeek() = spending(SyntheticFixtures.spendingWeek, "phone-spending-week.png")

    @Test
    fun spendingYear() = spending(SyntheticFixtures.spendingYear, "phone-spending-year.png")

    @Test
    fun spendingLargeNumbers() = spending(SyntheticFixtures.spendingLarge, "phone-spending-large.png")

    @Test
    fun spendingEmpty() = spending(SyntheticFixtures.spendingEmpty, "phone-spending-empty.png")

    @Test
    fun spendingError() = spending(SyntheticFixtures.spendingError, "phone-spending-error.png")

    @Test
    fun categoryTransactions() {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.SPENDING) {
                CategoryTransactionsScreen(
                    state = SyntheticFixtures.categoryTransactions,
                    onBack = {},
                    onEntryClick = {},
                    snackbarHostState = rememberSnackbarHost(),
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("phone-spending-category.png"))
    }

    /**
     * Five destinations on the narrowest common phone at 130 % text: every label must stay on
     * one line and whole. Rendered for review and asserted below.
     */
    @Test
    @Config(qualifiers = NARROW_PHONE)
    fun navigationBar_fiveItems_fitAt360dp_andFontScale130() {
        composeRule.setContent {
            PhoneFrame(TopLevelDestination.SPENDING, fontScale = 1.3f) {
                SpendingScreen(state = SyntheticFixtures.spendingMonth, actions = SpendingActions())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("phone360-nav-font130.png"))
        assertNavigationLabelsAreWhole()
    }

    private fun assertNavigationLabelsAreWhole() {
        listOf("Ledger", "Accounts", "Budgets", "Spending", "Settings").forEach { label ->
            val layout = textLayout(hasText(label) and hasAnyAncestor(isSelectable()))
            assertEquals("$label must stay on one line", 1, layout.lineCount)
            assertFalse("$label must not be cut off", layout.hasVisualOverflow)
        }
    }

    private fun textLayout(matcher: SemanticsMatcher): TextLayoutResult {
        val node = composeRule.onNode(matcher, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    /** At Android's largest text on the narrowest phone, nothing the page is about may be cut. */
    private fun assertMonthIsWhole() {
        val layout = textLayout(hasText("November 2026"))
        assertEquals("The month must stay on one line", 1, layout.lineCount)
        // Centred text reports its whole line as its width, so the glyphs are measured instead.
        val textWidth = layout.getLineRight(0) - layout.getLineLeft(0)
        assertTrue("The month must not be cut off", textWidth <= layout.size.width + 1 && !layout.didOverflowHeight)
        composeRule.onNode(hasText("This month")).assertIsDisplayed()
        assertNavigationLabelsAreWhole()
    }

    @Test
    @Config(qualifiers = NARROW_PHONE)
    fun spendingFontScale200() {
        spending(SyntheticFixtures.spendingPastMonth, "phone360-spending-font200.png", fontScale = 2f)
        assertMonthIsWhole()
    }

    @Test
    @Config(qualifiers = NARROW_PHONE)
    fun budgetsFontScale200() {
        budgets(SyntheticFixtures.budgetsPastMonth, "phone360-budgets-font200.png", fontScale = 2f)
        assertMonthIsWhole()
    }

    @Test
    @Config(qualifiers = NARROW_PHONE)
    fun ledgerDueFontScale200() = ledger(SyntheticFixtures.ledgerDue, "phone360-ledger-due-font200.png", fontScale = 2f)

    @Test
    @Config(qualifiers = NARROW_PHONE)
    fun ledgerSearchFontScale200() =
        ledger(SyntheticFixtures.ledgerSearch, "phone360-ledger-search-font200.png", fontScale = 2f)

    @Test
    fun spendingPastMonth() = spending(SyntheticFixtures.spendingPastMonth, "phone-spending-past-month.png")

    private fun dialog(file: String, themeMode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) {
        composeRule.setContent { BudgetTrackerTheme(themeMode = themeMode, reduceMotion = true, content = content) }
        if (file.contains("export")) {
            composeRule.onNode(hasContentDescription("Export this period as CSV")).performClick()
        } else if (file.contains("stop")) {
            composeRule.onNode(hasContentDescription("Stop repeating Utility bills", substring = true)).performClick()
        }
        composeRule.onNode(isDialog()).captureRoboImage(reviewFile(file))
    }

    @Test
    fun exportDialog() = dialog("phone-dialog-export.png") {
        SpendingScreen(SyntheticFixtures.spendingMonth, SpendingActions())
    }

    @Test
    fun stopRepeatingDialog() = dialog("phone-dialog-stop.png") {
        val state = SyntheticFixtures.ledgerDue
        Column { RepeatingSlip(state.repeating, state.currentYear, onStop = {}) }
    }

    @Test
    fun rangePickerLight() = dialog("phone-dialog-range-light.png") { RangePicker() }

    @Test
    fun rangePickerDark() = dialog("phone-dialog-range-dark.png", ThemeMode.DARK) { RangePicker() }

    @Composable
    private fun RangePicker() {
        val first = LocalDate.of(2026, 12, 7).toEpochDay()
        RangePickerDialog(first, first + 9, onConfirm = { _, _ -> }, onDismiss = {})
    }
}
