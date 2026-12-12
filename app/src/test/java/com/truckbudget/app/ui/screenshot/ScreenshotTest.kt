package com.truckbudget.app.ui.screenshot

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.accounts.AccountsActions
import com.truckbudget.app.ui.accounts.AccountsScreen
import com.truckbudget.app.ui.ledger.LedgerScreen
import com.truckbudget.app.ui.ledger.LedgerUiState
import com.truckbudget.app.ui.navigation.TopLevelDestination
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.TransactionSheetUiState
import com.truckbudget.app.ui.transaction.TransactionSlip
import com.truckbudget.app.ui.transaction.TransactionSlipSave
import java.util.Locale
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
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
    fun sheetTransferBetweenCurrencies() = sheet(SyntheticFixtures.sheetTransferFx, "phone-sheet-transfer-fx.png")

    @Test
    fun sheetInvalidAmount() = sheet(SyntheticFixtures.sheetError, "phone-sheet-error.png")
}
