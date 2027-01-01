---
name: Budget Tracker
description: A ruled cash book on the phone. Every entry is one ruled line, and figures stand in fixed columns.
colors:
  # Light theme: ledger paper
  paper: "#E8EEE5"
  paper-slip: "#F5F8F2"
  paper-low: "#E2E9DF"
  paper-mid: "#DCE4D8"
  paper-high: "#D6DFD2"
  paper-highest: "#CFD9CB"
  paper-dim: "#D3DCCF"
  ink: "#18201B"
  ink-faded: "#46534B"
  ledger-red: "#A61E1B"
  ledger-red-container: "#F4D7D2"
  on-ledger-red-container: "#410A07"
  rule-green-ink: "#2A6448"
  stamp-green: "#1F4535"
  stamp-green-container: "#C3DDCC"
  on-stamp-green-container: "#07251A"
  rule-green-tab: "#C9DCCF"
  on-rule-green-tab: "#0F2A1D"
  rule-strong: "#6A8175"
  rule-hairline: "#A9BDB0"
  # Dark theme: ledger board
  board: "#0F1612"
  board-slip: "#18211C"
  board-lowest: "#0B110E"
  board-low: "#141C17"
  board-mid: "#1A231E"
  board-high: "#222D27"
  board-highest: "#2A3630"
  board-bright: "#323E37"
  chalk: "#DCE3DC"
  chalk-faded: "#A7B5AC"
  ledger-red-lifted: "#F2897D"
  ledger-red-container-dark: "#5E1712"
  on-ledger-red-container-dark: "#FFDAD4"
  rule-green-lifted: "#8DC9A6"
  stamp-green-lifted: "#A9D5BB"
  on-stamp-green-lifted: "#0D2A1C"
  stamp-green-container-dark: "#224333"
  on-stamp-green-container-dark: "#C4EBD3"
  rule-green-tab-dark: "#2A4537"
  on-rule-green-tab-dark: "#C9E8D5"
  rule-strong-dark: "#6F877A"
  rule-hairline-dark: "#314539"
typography:
  display-small:
    fontFamily: "Roboto, sans-serif"
    fontSize: "34sp"
    fontWeight: 400
    lineHeight: "40sp"
    letterSpacing: "-0.02em"
    fontFeature: "tnum, lnum"
  headline-medium:
    fontFamily: "Roboto, sans-serif"
    fontSize: "28sp"
    fontWeight: 400
    lineHeight: "34sp"
    letterSpacing: "-0.015em"
    fontFeature: "tnum, lnum"
  headline-small:
    fontFamily: "Roboto, sans-serif"
    fontSize: "24sp"
    fontWeight: 400
    lineHeight: "30sp"
    letterSpacing: "-0.01em"
    fontFeature: "tnum, lnum"
  title-large:
    fontFamily: "Roboto, sans-serif"
    fontSize: "22sp"
    fontWeight: 500
    lineHeight: "28sp"
    fontFeature: "tnum, lnum"
  title-medium:
    fontFamily: "Roboto, sans-serif"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "22sp"
    letterSpacing: "0.01em"
    fontFeature: "tnum, lnum"
  title-small:
    fontFamily: "Roboto, sans-serif"
    fontSize: "14sp"
    fontWeight: 500
    lineHeight: "20sp"
    letterSpacing: "0.01em"
    fontFeature: "tnum, lnum"
  body-large:
    fontFamily: "Roboto, sans-serif"
    fontSize: "16sp"
    fontWeight: 400
    lineHeight: "22sp"
    letterSpacing: "0.01em"
    fontFeature: "tnum, lnum"
  body-medium:
    fontFamily: "Roboto, sans-serif"
    fontSize: "14sp"
    fontWeight: 400
    lineHeight: "20sp"
    letterSpacing: "0.01em"
    fontFeature: "tnum, lnum"
  body-small:
    fontFamily: "Roboto, sans-serif"
    fontSize: "12sp"
    fontWeight: 400
    lineHeight: "16sp"
    letterSpacing: "0.02em"
    fontFeature: "tnum, lnum"
  label-large:
    fontFamily: "Roboto, sans-serif"
    fontSize: "14sp"
    fontWeight: 500
    lineHeight: "20sp"
    letterSpacing: "0.02em"
  label-medium:
    fontFamily: "Roboto, sans-serif"
    fontSize: "12sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.04em"
  label-small:
    fontFamily: "Roboto, sans-serif"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.04em"
  column-head:
    fontFamily: "Roboto, sans-serif"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.1em"
    fontFeature: "c2sc, smcp, tnum, lnum"
  balance:
    fontFamily: "Roboto, sans-serif"
    fontSize: "22sp"
    fontWeight: 400
    lineHeight: "28sp"
    letterSpacing: "-0.01em"
    fontFeature: "tnum, lnum"
  amount:
    fontFamily: "Roboto, sans-serif"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "22sp"
    fontFeature: "tnum, lnum"
  currency:
    fontFamily: "Roboto, sans-serif"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.08em"
    fontFeature: "c2sc, smcp, tnum, lnum"
  slip-amount:
    fontFamily: "Roboto, sans-serif"
    fontSize: "34sp"
    fontWeight: 400
    lineHeight: "40sp"
    letterSpacing: "-0.02em"
    fontFeature: "tnum, lnum"
rounded:
  extra-small: "2dp"
  small: "2dp"
  medium: "3dp"
  large: "4dp"
  extra-large: "4dp"
spacing:
  hair: "2dp"
  xs: "4dp"
  sm: "6dp"
  row-v: "10dp"
  md: "12dp"
  page-margin: "16dp"
  day-top: "20dp"
  lg: "24dp"
  xl: "32dp"
  fab-clearance: "96dp"
components:
  ledger-page:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    width: "840dp"
  ledger-page-dark:
    backgroundColor: "{colors.board}"
    textColor: "{colors.chalk}"
    width: "840dp"
  ledger-head-column:
    typography: "{typography.balance}"
    textColor: "{colors.ink}"
    padding: "4dp 12dp 12dp 12dp"
    width: "156dp-240dp"
  ledger-head-name:
    typography: "{typography.column-head}"
    textColor: "{colors.rule-green-ink}"
  day-head:
    typography: "{typography.title-small}"
    textColor: "{colors.ink}"
    padding: "20dp 16dp 6dp 16dp"
  entry-row:
    typography: "{typography.body-large}"
    textColor: "{colors.ink}"
    padding: "10dp 16dp"
    height: "56dp"
  money-column:
    typography: "{typography.amount}"
    width: "200dp"
  amount-money-in:
    typography: "{typography.amount}"
    textColor: "{colors.ink}"
  amount-money-out:
    typography: "{typography.amount}"
    textColor: "{colors.ledger-red}"
  amount-transfer:
    typography: "{typography.amount}"
    textColor: "{colors.rule-green-ink}"
  amount-money-in-dark:
    textColor: "{colors.chalk}"
  amount-money-out-dark:
    textColor: "{colors.ledger-red-lifted}"
  amount-transfer-dark:
    textColor: "{colors.rule-green-lifted}"
  ink-stamp-fab:
    backgroundColor: "{colors.stamp-green}"
    textColor: "{colors.paper-slip}"
    rounded: "{rounded.small}"
    size: "56dp"
  ink-stamp-fab-dark:
    backgroundColor: "{colors.stamp-green-lifted}"
    textColor: "{colors.on-stamp-green-lifted}"
    rounded: "{rounded.small}"
    size: "56dp"
  button-primary:
    backgroundColor: "{colors.stamp-green}"
    textColor: "{colors.paper-slip}"
    typography: "{typography.label-large}"
    rounded: "{rounded.small}"
    height: "52dp"
  button-text-destructive:
    textColor: "{colors.ledger-red}"
    rounded: "{rounded.small}"
    height: "48dp"
  ruled-tab:
    backgroundColor: "transparent"
    textColor: "{colors.ink}"
    typography: "{typography.label-large}"
    rounded: "{rounded.extra-small}"
    height: "40dp"
  ruled-tab-selected:
    backgroundColor: "{colors.rule-green-tab}"
    textColor: "{colors.on-rule-green-tab}"
    rounded: "{rounded.extra-small}"
    height: "40dp"
  ruled-tab-selected-dark:
    backgroundColor: "{colors.rule-green-tab-dark}"
    textColor: "{colors.on-rule-green-tab-dark}"
    rounded: "{rounded.extra-small}"
    height: "40dp"
  ruled-text-field:
    backgroundColor: "transparent"
    textColor: "{colors.ink}"
    typography: "{typography.body-large}"
    padding: "0dp"
  slip-amount-field:
    typography: "{typography.slip-amount}"
    textColor: "{colors.ink}"
  slip-sheet:
    backgroundColor: "{colors.paper-slip}"
    textColor: "{colors.ink}"
    rounded: "4dp 4dp 0 0"
    padding: "0 16dp 16dp 16dp"
  slip-sheet-dark:
    backgroundColor: "{colors.board-slip}"
    textColor: "{colors.chalk}"
    rounded: "4dp 4dp 0 0"
    padding: "0 16dp 16dp 16dp"
  slip-grip:
    backgroundColor: "{colors.rule-strong}"
    width: "36dp"
    height: "3dp"
  slip-dialog:
    backgroundColor: "{colors.paper-slip}"
    rounded: "{rounded.large}"
  navigation-bar:
    backgroundColor: "{colors.paper-low}"
    textColor: "{colors.ink}"
  navigation-bar-selected:
    backgroundColor: "{colors.rule-green-tab}"
    textColor: "{colors.rule-green-ink}"
  navigation-bar-dark:
    backgroundColor: "{colors.board-low}"
    textColor: "{colors.chalk}"
  empty-page:
    typography: "{typography.headline-small}"
    padding: "32dp 16dp"
    width: "560dp"
---

# Design System: Budget Tracker

## Overview

**Creative North Star: "The Ruled Cash Book"**

The app is a cash-book page, not a dashboard. The ledger screen opens on a head of balances, one ruled column per account, closed by a double rule. Under it the entries run as ruled lines grouped by day, with every figure in a fixed right-hand money column. Structure comes from 1dp rules, a double rule and small tracked capitals. There are no cards, tiles or hero numbers. Light theme is green-grey ledger paper in near-black ink. Dark theme is a green-black ledger board in paper-grey ink. Both share one red for money out and one rule-green for transfers and structure.

The density is that of an operating surface: a tight Material 3 scale (steps of 1.125 to 1.2), 56dp entry rows, a 16dp page margin, and nothing ornamental. Material 3 components are kept for behaviour and accessibility, then restyled in the ledger's terms. The FAB becomes a square ink stamp, the bottom sheet a paper slip, filter chips ruled tabs, and filled text fields plain ruled lines. Dynamic colour is off on purpose: the ink colours carry meaning, so the wallpaper must not overwrite them.

The signature moment is the **rule-in**. A newly written or edited entry draws its hairline from left to right in the stronger rule ink while its figures rise into place. The head balances change digit by digit without the column moving. With the system's "Remove animations" setting on, both become an instant cut.

**Key Characteristics:**
- Ruled lines and columns instead of containers: 1dp hairlines, a strong rule under each day head, a double rule under the ledger head.
- Colour shows the direction of the money: ink for money in, ledger red with a typographic minus for money out, rule-green with an arrow for transfers.
- Tabular lining figures right-aligned in a fixed money column. Figures shrink to fit and never wrap.
- Small tracked capitals as column heads for account names, field labels and currency codes.
- Square-cut corners, 2 to 4dp at most.
- Depth from a lighter sheet of paper (the slip), not from shadow.
- One motion grammar: an exponential ink ease, with an instant cut under reduced motion.

### Where the build differs from the brief

The build is the record. These differences from the direction contract are deliberate or accepted:
- **Small caps.** The contract asks for small caps. Column heads ask for `c2sc, smcp`, but the text is upper-cased in code and Roboto has no true small caps, so what renders is small, tracked full capitals at 11sp. The rendered result is the rule.
- **Ledger head scrolling.** The contract says "scrolling sideways past three accounts". The build scrolls when the accounts at 156dp each are wider than the page. Columns are then sized so that 3.25 show, with the fourth peeking at the edge. On a phone this starts at three accounts. On a tablet up to five columns sit still.
- **Day head rule.** The contract asks for "one rule" under a day head. The build uses the strong rule-green ink there, a step heavier in colour than the entry hairlines. The money-column rule also runs through the day head.
- **Day net colour.** A negative day net is ledger red. A positive day net is faded ink (body-medium), not full money-in ink, so the day total stays quieter than the entries.
- **Navigation.** The contract names the Material navigation bar. From 600dp wide the build switches to a navigation rail in the same colours. With five destinations, labels shrink one step at a time (down to 9dp, whatever the font scale) instead of clipping or wrapping, and stay whole at 360dp and 200% font scale.
- **Page cap scope.** The 840dp page cap applies to the ledger, Budgets, Spending (and its category entries page) and Settings screens and their top bars. Accounts runs full width.

### Known gaps (not rules)

The finish review left these open. They are not part of the system yet, and future surfaces must not treat them as settled:
- **A dedicated figure face.** Figures are set in the platform sans (Roboto) with `tnum, lnum`. A face drawn for figures is still open.
- **Wide-screen cash-book columns.** On tablets the ledger is a single 840dp column with one money column. The Dr/Cr or per-account columns of a real cash book are not built.
- **A day closing line.** Days open with a head and net but have no closing rule or carried total.

## Colors

A two-ink ledger palette, with red and rule-green as the only chromatic voices, on a paper or board ground that has a slight green cast.

### Primary
- **Stamp Green** (#1F4535 light / #A9D5BB dark): Material `primary`. The ink stamp FAB, the filled primary button ("Save entry") and the surface tint. Text on it is Paper Slip (#F5F8F2) in light and #0D2A1C in dark. Containers are #C3DDCC / #224333.

### Secondary
- **Rule-Green Ink** (#2A6448 light / #8DC9A6 dark): Material `secondary`, and the semantic `transfer` and `ruleStrong` tokens. Transfer titles and amounts, column-head labels, the double rule, day-head rules, the focused field indicator, the cursor and the selected tab border.
- **Rule-Green Tab** (#C9DCCF light / #2A4537 dark): `secondaryContainer`. Fill for selected ruled tabs, segmented buttons and the navigation indicator. Text on it is #0F2A1D / #C9E8D5.

### Tertiary
- **Ledger Red** (#A61E1B light / #F2897D dark): `tertiary`, `error` and the semantic `moneyOut` token. Money out, negative balances and nets, destructive text buttons, field errors. Containers are #F4D7D2 / #5E1712, with text #410A07 / #FFDAD4.

### Neutral
- **Paper** (#E8EEE5) / **Board** (#0F1612): `background` and `surface`, and the window background in `res/values*/colors.xml`.
- **Paper Slip** (#F5F8F2) / **Board Slip** (#18211C): the semantic `slip` token. Bottom sheets and dialogs. In light it is also `surfaceContainerLowest` and `surfaceBright`; in dark it is `surfaceContainerHigh`.
- **Paper tonal steps**: Low #E2E9DF (nav bar and rail), Mid #DCE4D8 (`surfaceVariant`, `surfaceContainer`), High #D6DFD2, Highest #CFD9CB, Dim #D3DCCF. **Board tonal steps**: Lowest #0B110E, Low #141C17 (nav), Mid #1A231E, High #222D27 (`surfaceVariant`), Highest #2A3630, Bright #323E37.
- **Ink** (#18201B, 14.1:1 on paper) / **Chalk** (#DCE3DC, 14.0:1 on board): `onSurface`, and the semantic `moneyIn` token.
- **Faded Ink** (#46534B, 6.9:1) / **Faded Chalk** (#A7B5AC, 8.6:1): `onSurfaceVariant`. Notes, account names in rows, currency codes in the head, positive day nets, category icons.
- **Strong Rule** (#6A8175, 3.6:1 / #6F877A, 4.7:1): `outline`. Unfocused field underline, segmented and outlined button borders, the slip grip.
- **Hairline Rule** (#A9BDB0 / #314539): `outlineVariant` and the semantic `rule` token. Row hairlines, column rules in the head and money column, unselected tab borders.

### Semantic ledger tokens (`Ledger.colors`)

| Token | Light | Dark | Use |
|---|---|---|---|
| `moneyIn` | Ink #18201B | Chalk #DCE3DC | Income amounts, non-negative balances |
| `moneyOut` | Ledger Red #A61E1B | #F2897D | Expense amounts, negative balances and nets, destructive actions |
| `transfer` | Rule-Green Ink #2A6448 | #8DC9A6 | Transfer title and amounts |
| `rule` | Hairline #A9BDB0 | #314539 | Row and column hairlines |
| `ruleStrong` | Rule-Green Ink #2A6448 | #8DC9A6 | Double rule, day-head rule, column heads, focus, rule-in stroke |
| `slip` | Paper Slip #F5F8F2 | Board Slip #18211C | Sheets and dialogs |

`ruleStrong` (rule-green ink) is a different colour from Material `outline` ("Strong Rule" grey-green). Use `ruleStrong` for structure and emphasis, and `outline` for control boundaries.

### Named Rules
**The Ink Means Money Rule.** The colour of a figure says which way the money moved, and nothing else does. Money in is ink, money out is ledger red with a typographic minus (U+2212), and a transfer is rule-green with an arrow (→). Never colour a figure for decoration, and never show direction by colour alone. The sign or arrow is always there too. Budgets adds one explicit status exception: ledger red marks a category or month that is over budget. That state is also written as “Over” or “Over by” and, on the progress line, marked by an ink tick; it never depends on red alone. Ordinary spending and budget limits stay ink.

**The Read-Through-Ledger Rule.** Screens read `Ledger.colors` and `MaterialTheme.colorScheme`, never raw colour constants, so light and dark stay paired.

**The No Wallpaper Rule.** Dynamic colour stays off. The paper, the board and the inks are the brand.

## Typography

**Body Font:** Roboto (the platform default sans, `FontFamily.Default`)
**Figures:** the same face with `tnum, lnum` on every body, title, headline and ledger figure style.
**Column heads:** the same face upper-cased and tracked (0.08 to 0.1em), asking for `c2sc, smcp`.

**Character:** One plain face, working like the print of a ruled book: tight, numeric and even-width in its figures. Hierarchy comes from size, weight and tracked capitals, not from a second family.

### Hierarchy
- **Display Small** (400, 34sp/40sp, -0.02em): defined but not yet used by any screen. The slip amount uses the same metrics.
- **Headline Medium / Small** (400, 28sp/34sp and 24sp/30sp): the converted amount on a cross-currency transfer slip (Medium), and empty-page headings (Small).
- **Title Large** (500, 22sp/28sp): top app bar titles, slip titles ("New entry"), and the amount field on the account slip.
- **Title Medium / Small** (500, 16sp/22sp and 14sp/20sp): account names in Accounts. Day heads use Title Small set at SemiBold (600).
- **Body Large / Medium / Small** (400, 16/14/12sp): entry title, entry note, the account line under an entry. Day nets use Body Medium.
- **Label Large / Medium / Small** (500, 14/12/11sp, 0.02 to 0.04em): buttons, tabs, navigation labels. No figure features.

### Ledger styles (`Ledger.type`)
- **Column Head** (500, 11sp/16sp, 0.1em, upper-cased): account names in the ledger head, field labels on the slip, column heads in Accounts, the placeholder page head. Colour is `ruleStrong`.
- **Balance** (400, 22sp/28sp, -0.01em): head and account balances, right-aligned, inside FitWidth.
- **Amount** (500, 16sp/22sp): an entry's figure in the money column.
- **Currency** (500, 11sp/16sp, 0.08em): the ISO code set 4dp after a figure, on the same baseline and in the figure's colour. In the head and Accounts it sits below the balance in faded ink.
- **Slip Amount** (400, 34sp/40sp, -0.02em): the amount being written, right-aligned, with the currency code as a suffix.

### Named Rules
**The Fixed Column Rule.** Every figure is tabular, lining and right-aligned, so digits stand in columns. When a figure is too wide (large font scale, long balance), FitWidth scales it down from the right edge. It never wraps, clips or moves the column.

**The Column Head Rule.** A label that names a column or a field is a Column Head: 11sp, tracked, upper-cased, rule-green. It labels data that sits directly below it, the way a printed cash book heads its columns. It is not a free-floating section title.

## Layout

The page is a single ruled column with a 16dp margin (`PageMargin`). On the ledger, everything (top bar, head, double rule, day heads, rows) is capped at **840dp** and centred, so on a tablet each figure stays within reach of its entry. The paper still fills the whole screen behind it.

- **Ledger head:** one column per active account, each **156dp to 240dp** wide. If every column fits at 156dp, they share the width up to 240dp and the head stays still. Otherwise it scrolls sideways, with columns at width ÷ 3.25 so a fourth column peeks. Columns are divided by a 1dp hairline. Column padding is 12dp at the sides, 4dp on top and 12dp at the bottom, with a 6dp gap between name and balance.
- **Money column:** 40% of the row width inside the margins on phones, capped at **200dp × font scale**. Its left rule is a 1dp hairline drawn down every row and day head, half a margin (8dp) left of the column, so the rows read as one continuous column. RTL mirrors it.
- **Rows:** entry rows are at least 56dp tall with 10dp vertical padding. Account rows are at least 64dp with 12dp vertical padding. Day heads have 20dp top and 6dp bottom padding. Text and money columns are separated by a 16dp end gap.
- **Rhythm:** gaps of 2, 4, 6, 12, 16, 20, 24 and 32dp. Lists end with 96dp bottom padding to clear the FAB.
- **Empty pages:** max 560dp wide, 32dp vertical padding. A heading, 12dp, a hairline, 12dp, body text, then 24dp and the action.
- **Navigation:** a Material navigation bar below 600dp. From 600dp a navigation rail. Both use the Low paper step and the tab-green indicator.
- **Touch targets:** buttons and field-like controls are at least 48dp tall, the primary slip action 52dp, tabs 40dp inside the chip's own target.

## Elevation & Depth

The system is flat and tonal. Depth comes from paper: a slip is a lighter sheet (Paper Slip / Board Slip) laid on the page with `tonalElevation = 0`, and the navigation bar is one paper step lower. The ink stamp FAB is the only lifted element.

### Shadow Vocabulary
- **Stamp rest** (Material elevation 2dp; pressed 1dp, hovered 3dp, focused 2dp): the ink stamp FAB only.
- **Scrim** (black, Material's default sheet scrim): behind an open slip.

### Named Rules
**The Slip Not Lift Rule.** A surface that comes forward is a lighter sheet of paper, not a shadow. Sheets and dialogs use the `slip` colour at tonal elevation 0.

## Shapes

Cut paper: square or nearly square. The Material shape scale is overridden to extra-small 2dp, small 2dp, medium 3dp, large 4dp and extra-large 4dp. Buttons and the FAB use small. Tabs, segmented buttons and outlined selectors use extra-small. Dialogs use large. A slip has 4dp top corners only. The slip grip and the stamp's inner border are fully square. Rules are the main form element:
- **Hairline:** 1dp.
- **Double rule:** a 1.5dp line, a 2dp gap, then a 1dp line, both in `ruleStrong`.
- **Day-head rule:** 1dp in `ruleStrong`.
- **Column rules:** 1dp in `rule`.
- **Stamp border:** a 1dp inset square at 75% alpha of the stamp's paper colour, 5dp inside the edge.

### Named Rules
**The Square Cut Rule.** No corner is rounder than 4dp, and nothing is a pill. When a Material default is rounder, cut it.

## Components

### Ledger head and double rule
A row of ruled account columns (see Layout). Each column holds the account name as a Column Head, the balance in Balance style as RollingFigures inside FitWidth, and the currency code in Currency style in faded ink, all right-aligned. Balance colour is `moneyIn`, or `moneyOut` when negative. A DoubleRule closes the head. It is also used under slip titles and under the placeholder page head.

### Day section
A day head over its entries. The label is "Today · Sat 12 Dec", "Yesterday · …", or just the date, with the year only when it is not the current year. It is Title Small SemiBold, up to two lines. The money column holds one net per currency in Body Medium plus Currency: red when negative, faded ink otherwise. A 1dp `ruleStrong` rule runs under it. It is a heading for TalkBack.

### Entry row
Character: one ruled line per entry.
- **Left:** a 16dp category icon in faded ink, 6dp, the category name in Body Large ink. A transfer has no icon and reads "Transfer → account" in `transfer`. The optional note follows in Body Medium faded ink, then the account in Body Small faded ink. Each has 2dp top padding and at most two lines.
- **Money column:** an amount line (Amount style plus Currency style, baseline-aligned, 4dp apart). Expense is `moneyOut` with "−". Income is `moneyIn`. A transfer is `transfer` with "→ ". A cross-currency transfer shows the sent amount, then "→ received amount" on a second line.
- **Rule:** a 1dp `rule` hairline at the bottom. The whole row is one click target and one spoken description.
- **Rule-in:** see Motion.

### Ledger search
A search icon in the ledger's top bar (shown once there are entries) opens the search in place, without leaving the page. The title becomes “Search the ledger” with a back arrow, and a panel replaces the balances: the words on a ruled text field, a “Filters” ruled tab that carries its count when any are set (“Filters · 3”), a “Clear” text button, and the number of entries found in faded ink at the end, on a line of its own when a large font leaves no room. The double rule closes the panel, and the results are ordinary day sections and entry rows whose day nets cover only what is shown. The ink stamp is hidden while searching. Back closes the search, and the ledger returns where it was scrolled.
- **Words:** every word must appear in the note, category or account names, in any case and with or without accents.
- **Filter slip:** a paper slip with Kind, Date, Amount, Account and Category. Choices are ruled tabs that toggle and apply at once; any choice within a group will do, and groups narrow each other. Only accounts and categories that entries use are offered. Amounts are plain numbers compared in each entry's own currency. The pinned action reads “Show 4 entries”, and TalkBack reads the new count after each choice.
- **Nothing found:** the written empty page, “No entries match”.

### Repeating entries
A new entry can repeat: under the date, the slip offers “Once”, “Every week” and “Every month” as ruled tabs, and one faded line gives the next date. Nothing is written by itself and nothing notifies. When the date comes, the entry waits above the newest day under a “Due” head, in the ledger's own columns, with “Due Sat 12 Dec · Every month” as its last line. Two actions sit under it in the entry's column: “Write in” (outlined), which writes the entry on its due date, and “Skip” (text), which lets that date pass. Both answer with a snackbar that names the entry and its date and offers Undo; a later one replaces it. Tapping the entry itself opens it on the slip (“Due entry”) to be changed before it is written in, which leaves the repeating entry as it was. “Write in” opens the same slip for a transfer between currencies, because what arrives differs every time. An entry several dates behind shows its oldest date first and says how many wait (“3 dates waiting”). A monthly entry from the 31st uses the last day of a shorter month and then returns to the 31st. The Due section steps aside while searching.
- **Repeating entries slip:** a repeat icon in the ledger's top bar, shown once something repeats, opens a slip that lists every repeating entry with its next date and “Stop repeating” in `moneyOut`, confirmed in a dialog that gives the note, category, amount and frequency. One faded line says that changing an entry for good means stopping it and writing a new one. Entries already written stay.

### Ink stamp FAB
The screen's one primary action. Material's 56dp FAB cut to 2dp corners, filled with Stamp Green and carrying a 1dp square inset border (46dp square) at 75% alpha. The icon is a 26dp "+". Only on the ledger (when accounts exist), Accounts and Budgets (when a limit can be created).

### Slip sheet
A ModalBottomSheet styled as a paper slip. It is `slip`-coloured with 4dp top corners and tonal elevation 0. Its grip is a square 36×3dp bar in `outline`, with 10dp above and 6dp below. It opens fully expanded and has no half-open stop. The body scrolls with 16dp side margins and 16dp bottom padding. The primary action is pinned under a hairline with 12dp vertical padding, above the navigation bar and the keyboard. Field order: title (Title Large) and double rule, mode selector, amount, account, category or target, date, repeat (new entries only), note, delete (edit only).
- **Mode selector:** a Material segmented button row (Expense, Income, Transfer) on 2dp corners. The active segment has the tab-green fill and a `ruleStrong` border. Inactive segments are transparent with an `outline` border.
- **Primary action:** a filled Stamp Green button, 2dp corners, at least 52dp tall, full width.
- **Destructive action:** a text button in `moneyOut`, full width, at least 48dp.
- **Dialogs:** the currency picker and confirmation dialogs use the `slip` colour on 4dp corners. The currency list is at most 560dp tall. The date picker dialog takes the 4dp corners but keeps Material's default container colour (the High paper step in light, Board Slip in dark). The date-range picker is on `slip`, and the days between its ends are marked with `ruleStrong` at 35% over `slip`, because the tab green vanishes on the paper.

### Ruled tabs
Material's filter chip cut to 2dp corners and 40dp tall. Unselected tabs are transparent with a 1dp `rule` border and ink label. Selected tabs have the tab-green fill, a 1dp `ruleStrong` border and on-tab text. Optional 18dp leading icon. Each stands in a 48dp slot, so wrapped lines (`RuledTabRow`, 8dp between tabs) have 8dp of air and full touch targets without extra spacing. TalkBack calls them radio buttons in one group, or checkboxes where several can be on (the filter slip). Used for account, category, account-type, currency, period and theme choices.

### Ruled text field
A Material filled text field reduced to a written line. It has no fill, and the 16dp inner side padding is removed, so text and suffix sit on the page margin. The underline is `outline` when unfocused and `ruleStrong` when focused, and the cursor is `ruleStrong` (red on error). Amount fields are right-aligned with the currency code as a Currency-style suffix. Helper and error text goes below as a FieldNote (Body Small, 4dp top, red on error). An error also belongs to the field for TalkBack, and is read out when it appears.

### Month budget head
The Budgets page opens with previous/next month controls and an optional return to “This month”, followed by ruled currency tabs only when accounts use more than one currency. Archived accounts keep their currencies and reports selectable; creating a new limit requires an active account in the selected currency. Three ruled columns—SPENT, BUDGETED and LEFT (or OVER)—summarize the selected month and currency. SPENT is every expense in the month. LEFT/OVER is BUDGETED minus the spending in budgeted categories only, so a category without a limit never eats into the limits that exist. Spending in categories without a limit is written under the head as one faded line, “Unbudgeted spending: 154.29 EUR”, shown only when limits exist and it is non-zero; the head therefore never claims SPENT − BUDGETED = LEFT. Sums use exact `Long` arithmetic; an overflow shows the written error page instead of a wrapped figure. Figures are right-aligned and shrink to fit; the head closes with the double rule. Month and currency changes come from the single page state, and the current month follows the zone clock across midnight and month rollover.

### Budget line
One ruled line per expense-category limit. The left side has the category icon and name over a thin square progress line and a written remainder: “57.20 EUR left” or “Over by 18.50 EUR”. The fixed money column holds spent over the limit. Ordinary spending is ink; an over-budget line is full-width red with a small ink tick at the limit position and an explicit written overage. Each line is one click target and one TalkBack description. Add and edit use the same paper-slip grammar as transaction entry, with only eligible expense categories and strict minor-unit parsing.

### Copy last month's limits
When the selected month has no limits in the selected currency and the previous month had some, the empty page's action becomes “Copy N limits from November 2026” instead of “Set a budget”. Copying is one transaction. It takes only limits for active expense categories, never overwrites a limit already set for the month, and reports failure as a written notice.

### Spending link
The category chart no longer lives on Budgets. Below the limits, a ruled row “Spending by category →” opens the Spending destination on the same month and currency, replacing any saved Spending state.

### Spending page
A fifth destination that answers “where did the money go?” for one currency and one period. It uses the cash-book grammar, not a dashboard.
- **Period:** ruled tabs Day, Week, Month, Year, All and Range. They stand on one line, 6dp apart with 4dp less side padding than other tabs; where they do not fit, the line scrolls sideways and the chosen tab is brought into view. Range opens the Material date-range picker on 4dp corners. Below them, a period bar (shared with Budgets) holds ‹ label › and, away from the current period, a return action, which takes the next line when a large font leaves no room. The label is never cut. Weeks start on the locale's first day. A range steps by its own length. All has no arrows.
- **Currency:** ruled currency tabs only when more than one currency is in use. Currencies are never added together.
- **Head:** two ruled columns, SPENT and ENTRIES, closed by the double rule.
- **Over time (trend strip):** flat Vico columns in faded ink on `rule` guidelines with a `ruleStrong` baseline, under a section head naming the bucket (PER DAY, PER WEEK, PER MONTH, PER YEAR). Day has no strip. Week and Month use days. Year uses months. Range and All adapt: days up to 31 days, weeks up to 90 days, months up to 36 months, then years. All runs from the first to the last day with spending. Empty buckets are drawn as zero. The strip is hidden when there are fewer than two buckets. Axis steps and labels come from `Long` minor units, and the strip has one spoken summary. A faded line under it gives the highest bucket in figures (“Highest: Wed 2 Dec, 150.00 EUR”). The summary says the same and counts the buckets without spending up to today, never days still to come.
- **By category:** one ruled line per category, largest first (ties by name). The left side shows the icon, the name (with “(archived)” after it when it applies), a thin share rule and the entry count. The money column shows the amount over its percentage. Percentages are shown to one decimal and always add up to exactly 100.0% (largest remainder). A share too small to show reads “<0.1%” and keeps a 2dp stub on its rule. Only in Month view, a category over its limit for that month and currency has a red rule and a written “Over budget by X”. Each line is one click target and one spoken description.
- **Export:** a download icon in the top bar first says in a dialog what the file will hold, because it is more than the page adds up. It then writes the page's period and currency as a CSV file through the system file picker: every entry with money in that currency (income, expenses and transfers), oldest first. The result is a snackbar. Cells and decimals follow the locale (`;` and a decimal comma where the locale writes one), so spreadsheets open the file correctly.
- **Drill-down:** a line opens that category's entries for the same period and currency, on a page with a back top bar, a head of period, total and entries, and day sections of entry rows. The total always equals the line's figure. Edit, delete and undo work as on the ledger. All-time drill-down uses open bounds.
- **States:** a written empty page (“No expenses for December 2026”) instead of axes, and a separate one when there are no accounts; a written error page when a figure overflows or the query fails. The figures, the trend and the over-budget flags for a selection all come from one query result, so a month or currency switch never mixes two selections.

### Settings rows
Settings is one 840dp ruled page with Appearance, Security and Backup section heads. Theme uses the standard ruled tabs. The default-currency selector and the biometric turn-on/turn-off action are square outlined buttons at the row's end; explanatory copy wraps beside them at larger font scales. Backup has a short local-only explanation followed by paired Export JSON (stamp green) and Import JSON (outlined) actions. Operation results live beside their section as written notices, not transient toasts. Import confirmation is a slip-coloured dialog that explicitly names full replacement before the system file picker opens. Busy operations disable the other controls and show progress on the active action.

### Locked page
While preferences are unread or the biometric session is locked, no ledger or navigation content is composed. The locked page is a centred 560dp column on the paper or board ground: a small rule-green lock icon, headline, hairline, recovery copy and a 52dp Unlock button. Strong-biometric cancellation leaves this page in place with a manual retry. Unavailable hardware or enrolment adds an Open security settings action. The same authenticator guards both changing the preference and opening the app. Unlocking returns to the page that was left: only the place in the app is kept while locked, never its content on screen.

### Navigation
The Material navigation bar (rail from 600dp) on the Low paper step, tonal elevation 0. The indicator is the tab green. The selected icon is on-tab and the selected label is `ruleStrong`. Destinations: Ledger, Accounts, Budgets, Spending, Settings. Labels are one line and step down in size to fit rather than clip, down to 9dp. A category entries page keeps Spending lit, and reselecting Spending there returns to the Spending page.

### Motion
- **Ink ease:** cubic-bezier(0.16, 1, 0.3, 1). It arrives quickly and settles slowly.
- **Rule-in (560ms, ink ease):** the new entry's bottom hairline draws from the start edge to the end edge in `ruleStrong`, then rests as a `rule` hairline. Its figures fade from 35% to full opacity and settle 6dp upward. If the entry is off screen, the list scrolls to it first.
- **Rolling figures:** each character of a head balance keeps its own slot, keyed from the right. A changed digit slides in over 240ms (ink ease, half its height) and the old one slides out over 140ms, upward when rising and downward when falling. Unchanged characters stay still.
- **Row placement:** 220ms tween when entries reorder. No fade on insert or remove.
- **Reduced motion:** `LocalReduceMotion` is true when the system animator duration scale is 0 (or when the theme overrides it). Rule-in then snaps to the end, RollingFigures is plain text, and row placement has no animation. Everything is an instant cut.

## Do's and Don'ts

### Do:
- **Do** separate content with 1dp rules and column rules, and close a head with the double rule (1.5dp, 2dp gap, 1dp).
- **Do** set every figure in tabular lining numerals, right-aligned in the money column, with the currency code small after it on the same baseline.
- **Do** show money out in ledger red with a typographic minus (−), money in in ink, and transfers in rule-green with →.
- **Do** read colours from `Ledger.colors` and `MaterialTheme.colorScheme` so that light and dark stay paired.
- **Do** restyle Material components (FAB, sheet, chips, fields, segmented buttons) rather than replacing them, and keep their accessibility.
- **Do** cap the ruled ledger block at 840dp and centre it on wide screens.
- **Do** make every animation an instant cut when the system "Remove animations" setting is on.
- **Do** give each figure group one spoken description and hide its individual characters from TalkBack.

### Don't:
- **Don't** put a hero total-balance card over rounded transaction tiles. The ledger head and ruled rows replace both.
- **Don't** round any corner beyond 4dp or use pill shapes.
- **Don't** use a hyphen-minus for negative amounts. Use U+2212, which is as wide as a tabular digit.
- **Don't** turn on dynamic colour.
- **Don't** add shadows to show depth. Use the slip colour. The ink stamp is the one lifted element.
- **Don't** let a figure wrap or push its column. Scale it with FitWidth.
- **Don't** use red or rule-green for anything except money out, errors and destructive actions (red), or transfers and structure (green).
