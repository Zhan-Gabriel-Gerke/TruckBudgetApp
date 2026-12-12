package com.truckbudget.app.ui.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.ui.common.SlipBody
import com.truckbudget.app.ui.transaction.TransactionSlipSave
import com.truckbudget.app.ui.common.SlipGrip
import com.truckbudget.app.ui.common.SlipShape
import com.truckbudget.app.ui.budgets.BudgetsActions
import com.truckbudget.app.ui.budgets.BudgetsScreen
import com.truckbudget.app.ui.ledger.LedgerScreen
import com.truckbudget.app.ui.navigation.TopLevelDestination
import com.truckbudget.app.ui.navigation.railPageInsets
import com.truckbudget.app.ui.security.AppLockError
import com.truckbudget.app.ui.security.AppLockScreen
import com.truckbudget.app.ui.security.AppLockUiState
import com.truckbudget.app.ui.settings.SettingsActions
import com.truckbudget.app.ui.settings.SettingsScreen
import com.truckbudget.app.ui.theme.BudgetTrackerTheme
import com.truckbudget.app.ui.theme.Ledger
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.TransactionSlip
import java.util.Locale
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A landscape tablet, Material's expanded width class: 1280 x 800 dp at xhdpi. */
const val TABLET = "en-rGB-w1280dp-h800dp-land-xhdpi"

/**
 * Tablet design-review renders with [SyntheticFixtures]: from 600dp the app shell shows a
 * navigation rail instead of the bottom bar. Recorded by `./gradlew recordRoborazziDebug`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = TABLET)
class TabletScreenshotTest {

    @get:Rule(order = 0)
    val hostActivity = ComposeHostActivityRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Before
    fun fixLocale() {
        Locale.setDefault(Locale.UK)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @Test
    fun ledgerLight() {
        composeRule.setContent { TabletFrame { TabletLedger() } }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-ledger-light.png"))
    }

    @Test
    fun sheetExpense() {
        composeRule.setContent {
            TabletFrame(
                overlay = {
                    TabletSlipOverlay(
                        footer = { TransactionSlipSave(SyntheticFixtures.sheetExpense, onSave = {}) },
                    ) {
                        TransactionSlip(
                            state = SyntheticFixtures.sheetExpense,
                            actions = SlipActions(),
                            autoFocusAmount = false,
                        )
                    }
                },
            ) { TabletLedger() }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-sheet-expense.png"))
    }

    @Test
    fun budgetsLight() {
        composeRule.setContent {
            TabletFrame(selected = TopLevelDestination.BUDGETS) {
                BudgetsScreen(SyntheticFixtures.budgets, BudgetsActions(), rememberSnackbarHost())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-budgets-light.png"))
    }

    @Test
    fun budgetsOverDark() {
        composeRule.setContent {
            TabletFrame(selected = TopLevelDestination.BUDGETS, themeMode = ThemeMode.DARK) {
                BudgetsScreen(SyntheticFixtures.budgetsOver, BudgetsActions(), rememberSnackbarHost())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-budgets-over-dark.png"))
    }

    @Test
    fun settingsLight() {
        composeRule.setContent {
            TabletFrame(selected = TopLevelDestination.SETTINGS) {
                SettingsScreen(SyntheticFixtures.settingsImportSuccess, SettingsActions())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-settings-light.png"))
    }

    @Test
    fun settingsDark() {
        composeRule.setContent {
            TabletFrame(selected = TopLevelDestination.SETTINGS, themeMode = ThemeMode.DARK) {
                SettingsScreen(SyntheticFixtures.settings, SettingsActions())
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-settings-dark.png"))
    }

    @Test
    fun appLockDark() {
        composeRule.setContent {
            BudgetTrackerTheme(themeMode = ThemeMode.DARK, reduceMotion = true) {
                AppLockScreen(
                    state = AppLockUiState(isReady = true, isLocked = true, error = AppLockError.UNAVAILABLE),
                    onUnlock = {},
                    onOpenSecuritySettings = {},
                )
            }
        }
        composeRule.onRoot().captureRoboImage(reviewFile("tablet-app-lock-dark.png"))
    }
}

@Composable
private fun TabletLedger() {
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

/**
 * The expanded-width shell. This mirrors the rail branch of `AppNavHost` with the same
 * parameters, because that rail is inline in `AppNavHost` and this round changes no
 * production code.
 */
@Composable
private fun TabletFrame(
    overlay: (@Composable () -> Unit)? = null,
    selected: TopLevelDestination = TopLevelDestination.LEDGER,
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    BudgetTrackerTheme(themeMode = themeMode, reduceMotion = true) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    windowInsets = WindowInsets.safeDrawing,
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationRailItem(
                            selected = destination == selected,
                            onClick = {},
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(stringResource(destination.labelRes), maxLines = 1) },
                            colors = NavigationRailItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            ),
                        )
                    }
                }
                Box(Modifier.weight(1f).railPageInsets().fillMaxSize()) { content() }
            }
            overlay?.invoke()
        }
    }
}

/** The open slip, width-capped at Material's sheet maximum and centred, over the dimmed page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabletSlipOverlay(footer: @Composable () -> Unit, slip: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
                .fillMaxWidth()
                .padding(top = 72.dp),
            shape = SlipShape,
            color = Ledger.colors.slip,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column {
                SlipGrip()
                SlipBody(footer = footer, content = slip)
            }
        }
    }
}
