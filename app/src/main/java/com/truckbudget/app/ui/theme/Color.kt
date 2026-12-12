package com.truckbudget.app.ui.theme

import androidx.compose.ui.graphics.Color

// The Ruled Cash Book palette. Light is a green-grey ledger page in near-black ink; dark is a
// green-black ledger board in paper-grey ink. Contrast ratios (WCAG 2) are noted against the
// page colour; every text pairing is at least 4.5:1.

// region light: ledger paper

/** Page ground. */
internal val Paper = Color(0xFFE8EEE5)

/** A loose slip laid on the page (sheets, dialogs): a lighter sheet of the same paper. */
internal val PaperSlip = Color(0xFFF5F8F2)
internal val PaperLow = Color(0xFFE2E9DF)
internal val PaperMid = Color(0xFFDCE4D8)
internal val PaperHigh = Color(0xFFD6DFD2)
internal val PaperHighest = Color(0xFFCFD9CB)
internal val PaperDim = Color(0xFFD3DCCF)

/** Near-black ink: 14.1:1 on [Paper]. */
internal val Ink = Color(0xFF18201B)

/** Faded ink for secondary text: 6.9:1 on [Paper]. */
internal val InkFaded = Color(0xFF46534B)

/** Ledger red for money out: 6.3:1 on [Paper], 6.9:1 on [PaperSlip]. */
internal val LedgerRed = Color(0xFFA61E1B)
internal val LedgerRedContainer = Color(0xFFF4D7D2)
internal val OnLedgerRedContainer = Color(0xFF410A07)

/** Rule-green ink, used for transfers and as the brand ink: 5.9:1 on [Paper]. */
internal val RuleGreenInk = Color(0xFF2A6448)

/** Deep ledger green: the stamp and primary actions. 9.1:1 on [Paper]. */
internal val StampGreen = Color(0xFF1F4535)
internal val StampGreenContainer = Color(0xFFC3DDCC)
internal val OnStampGreenContainer = Color(0xFF07251A)

internal val RuleGreenTab = Color(0xFFC9DCCF)
internal val OnRuleGreenTab = Color(0xFF0F2A1D)

/** Strong rule (field outlines, focus): 3.6:1 on [Paper], enough for UI boundaries. */
internal val RuleStrong = Color(0xFF6A8175)

/** Hairline rule between rows and columns. Decorative, so it stays quiet. */
internal val RuleHairline = Color(0xFFA9BDB0)

// endregion

// region dark: ledger board

internal val Board = Color(0xFF0F1612)
internal val BoardSlip = Color(0xFF18211C)
internal val BoardLowest = Color(0xFF0B110E)
internal val BoardLow = Color(0xFF141C17)
internal val BoardMid = Color(0xFF1A231E)
internal val BoardHigh = Color(0xFF222D27)
internal val BoardHighest = Color(0xFF2A3630)
internal val BoardBright = Color(0xFF323E37)

/** Paper-grey ink: 14.0:1 on [Board]. */
internal val Chalk = Color(0xFFDCE3DC)

/** 8.6:1 on [Board]. */
internal val ChalkFaded = Color(0xFFA7B5AC)

/** The ledger red lifted for the board: 7.6:1 on [Board], 6.8:1 on [BoardSlip]. */
internal val LedgerRedLifted = Color(0xFFF2897D)
internal val LedgerRedContainerDark = Color(0xFF5E1712)
internal val OnLedgerRedContainerDark = Color(0xFFFFDAD4)

/** Rule-green ink on the board: 9.7:1 on [Board]. */
internal val RuleGreenLifted = Color(0xFF8DC9A6)

/** 11.3:1 on [Board]. */
internal val StampGreenLifted = Color(0xFFA9D5BB)
internal val OnStampGreenLifted = Color(0xFF0D2A1C)
internal val StampGreenContainerDark = Color(0xFF224333)
internal val OnStampGreenContainerDark = Color(0xFFC4EBD3)

internal val RuleGreenTabDark = Color(0xFF2A4537)
internal val OnRuleGreenTabDark = Color(0xFFC9E8D5)

/** 4.7:1 on [Board]. */
internal val RuleStrongDark = Color(0xFF6F877A)

/** Dim rule-green hairline. */
internal val RuleHairlineDark = Color(0xFF314539)

// endregion
