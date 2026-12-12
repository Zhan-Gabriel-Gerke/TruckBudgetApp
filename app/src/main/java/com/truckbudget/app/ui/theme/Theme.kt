package com.truckbudget.app.ui.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.truckbudget.app.data.settings.ThemeMode

private val LightColors = lightColorScheme(
    primary = StampGreen,
    onPrimary = PaperSlip,
    primaryContainer = StampGreenContainer,
    onPrimaryContainer = OnStampGreenContainer,
    inversePrimary = StampGreenLifted,
    secondary = RuleGreenInk,
    onSecondary = PaperSlip,
    secondaryContainer = RuleGreenTab,
    onSecondaryContainer = OnRuleGreenTab,
    tertiary = LedgerRed,
    onTertiary = PaperSlip,
    tertiaryContainer = LedgerRedContainer,
    onTertiaryContainer = OnLedgerRedContainer,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = PaperMid,
    onSurfaceVariant = InkFaded,
    surfaceTint = StampGreen,
    inverseSurface = Board,
    inverseOnSurface = Chalk,
    error = LedgerRed,
    onError = PaperSlip,
    errorContainer = LedgerRedContainer,
    onErrorContainer = OnLedgerRedContainer,
    outline = RuleStrong,
    outlineVariant = RuleHairline,
    scrim = Color.Black,
    surfaceBright = PaperSlip,
    surfaceDim = PaperDim,
    surfaceContainerLowest = PaperSlip,
    surfaceContainerLow = PaperLow,
    surfaceContainer = PaperMid,
    surfaceContainerHigh = PaperHigh,
    surfaceContainerHighest = PaperHighest,
)

private val DarkColors = darkColorScheme(
    primary = StampGreenLifted,
    onPrimary = OnStampGreenLifted,
    primaryContainer = StampGreenContainerDark,
    onPrimaryContainer = OnStampGreenContainerDark,
    inversePrimary = StampGreen,
    secondary = RuleGreenLifted,
    onSecondary = OnStampGreenLifted,
    secondaryContainer = RuleGreenTabDark,
    onSecondaryContainer = OnRuleGreenTabDark,
    tertiary = LedgerRedLifted,
    onTertiary = OnLedgerRedContainer,
    tertiaryContainer = LedgerRedContainerDark,
    onTertiaryContainer = OnLedgerRedContainerDark,
    background = Board,
    onBackground = Chalk,
    surface = Board,
    onSurface = Chalk,
    surfaceVariant = BoardHigh,
    onSurfaceVariant = ChalkFaded,
    surfaceTint = StampGreenLifted,
    inverseSurface = Chalk,
    inverseOnSurface = Board,
    error = LedgerRedLifted,
    onError = OnLedgerRedContainer,
    errorContainer = LedgerRedContainerDark,
    onErrorContainer = OnLedgerRedContainerDark,
    outline = RuleStrongDark,
    outlineVariant = RuleHairlineDark,
    scrim = Color.Black,
    surfaceBright = BoardBright,
    surfaceDim = Board,
    surfaceContainerLowest = BoardLowest,
    surfaceContainerLow = BoardLow,
    surfaceContainer = BoardMid,
    surfaceContainerHigh = BoardSlip,
    surfaceContainerHighest = BoardHighest,
)

/** Square or near-square corners: a ledger is cut paper, not pebbles. */
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp),
)

/**
 * Semantic ink for money and rules. Screens read these instead of raw colours so that light and
 * dark stay right.
 */
@Immutable
data class LedgerColors(
    /** Money in: black ink on paper, paper-grey on the board. */
    val moneyIn: Color,
    /** Money out: ledger red. */
    val moneyOut: Color,
    /** Transfers between the person's own accounts: rule-green. */
    val transfer: Color,
    /** Hairline row and column rules. */
    val rule: Color,
    /** The heavier rule pair under the ledger head and on the stamp. */
    val ruleStrong: Color,
    /** The slip laid over the page: sheets and dialogs. */
    val slip: Color,
)

private val LightLedgerColors = LedgerColors(
    moneyIn = Ink,
    moneyOut = LedgerRed,
    transfer = RuleGreenInk,
    rule = RuleHairline,
    ruleStrong = RuleGreenInk,
    slip = PaperSlip,
)

private val DarkLedgerColors = LedgerColors(
    moneyIn = Chalk,
    moneyOut = LedgerRedLifted,
    transfer = RuleGreenLifted,
    rule = RuleHairlineDark,
    ruleStrong = RuleGreenLifted,
    slip = BoardSlip,
)

val LocalLedgerColors = staticCompositionLocalOf { LightLedgerColors }

/**
 * `true` when the system "Remove animations" setting is on (animator duration scale 0). Motion
 * then becomes an instant cut.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Access to the ledger tokens next to [MaterialTheme]. */
object Ledger {
    val colors: LedgerColors
        @Composable @ReadOnlyComposable
        get() = LocalLedgerColors.current

    val type: LedgerType
        @Composable @ReadOnlyComposable
        get() = LocalLedgerType.current

    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalReduceMotion.current
}

/**
 * The app theme. Dynamic colour is deliberately off: the brand is the ledger page, and a
 * wallpaper-derived scheme would erase the ink colours that carry meaning.
 *
 * @param reduceMotion Overrides the system "Remove animations" setting; `null` reads it.
 */
@Composable
fun BudgetTrackerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    reduceMotion: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val systemReduceMotion = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }

    CompositionLocalProvider(
        LocalLedgerColors provides if (useDarkTheme) DarkLedgerColors else LightLedgerColors,
        LocalLedgerType provides DefaultLedgerType,
        LocalReduceMotion provides (reduceMotion ?: systemReduceMotion),
    ) {
        MaterialTheme(
            colorScheme = if (useDarkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
