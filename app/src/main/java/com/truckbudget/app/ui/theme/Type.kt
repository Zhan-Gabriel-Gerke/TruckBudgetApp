package com.truckbudget.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val Roboto = FontFamily.Default

/** Tabular lining figures: every digit has the same advance, so columns of figures align. */
private const val FIGURES = "tnum, lnum"

/**
 * Caps rendered as small caps where the face supports it (`c2sc`), with tabular figures. The
 * text itself is upper-cased by [ledgerLabel], so a face without `c2sc` still shows small,
 * tracked capitals, like the column heads of a cash book.
 */
private const val SMALL_CAPS = "c2sc, smcp, tnum, lnum"

/**
 * The Material 3 type scale on Roboto with a tight 1.125 to 1.2 step, as an operating surface
 * wants. Body and title roles carry tabular figures so any number in them lines up.
 */
val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = FIGURES,
    ),
    headlineMedium = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.015).em,
        fontFeatureSettings = FIGURES,
    ),
    headlineSmall = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = FIGURES,
    ),
    titleLarge = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = FIGURES,
    ),
    titleMedium = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = FIGURES,
    ),
    titleSmall = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = FIGURES,
    ),
    bodyLarge = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = FIGURES,
    ),
    bodyMedium = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.01.em,
        fontFeatureSettings = FIGURES,
    ),
    bodySmall = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.02.em,
        fontFeatureSettings = FIGURES,
    ),
    labelLarge = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.02.em,
    ),
    labelMedium = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.04.em,
    ),
    labelSmall = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.04.em,
    ),
)

/** Ledger-specific text styles that the Material scale has no role for. */
@Immutable
data class LedgerType(
    /** Small-caps column head: account names in the ledger head, field labels on the slip. */
    val columnHead: TextStyle,
    /** A balance in the ledger head. */
    val balance: TextStyle,
    /** An amount in an entry row's money column. */
    val amount: TextStyle,
    /** The currency code set after an amount, or a day net. */
    val currency: TextStyle,
    /** The amount being written on the slip. */
    val slipAmount: TextStyle,
)

internal val DefaultLedgerType = LedgerType(
    columnHead = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.em,
        fontFeatureSettings = SMALL_CAPS,
    ),
    balance = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = FIGURES,
    ),
    amount = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = FIGURES,
    ),
    currency = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.08.em,
        fontFeatureSettings = SMALL_CAPS,
    ),
    slipAmount = TextStyle(
        fontFamily = Roboto,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = FIGURES,
    ),
)

val LocalLedgerType = staticCompositionLocalOf { DefaultLedgerType }
