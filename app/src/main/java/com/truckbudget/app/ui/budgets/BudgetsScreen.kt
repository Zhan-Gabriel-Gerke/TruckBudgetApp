package com.truckbudget.app.ui.budgets

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.InkStampFab
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.theme.Ledger
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The widest the ruled page grows, as on the ledger. */
private val PAGE_MAX_WIDTH = 840.dp

/** The money column: as on the ledger, 40% of the row on a phone, capped (with the font scale). */
private const val MONEY_COLUMN_PHONE_SHARE = 0.40f
private val MONEY_COLUMN_MAX = 200.dp

/** What the budgets page can ask of its owner. */
@Immutable
data class BudgetsActions(
    val onPreviousMonth: () -> Unit = {},
    val onNextMonth: () -> Unit = {},
    val onCurrentMonth: () -> Unit = {},
    val onCurrencyChange: (String) -> Unit = {},
    val onAddBudget: () -> Unit = {},
    val onEditBudget: (Long) -> Unit = {},
    val onOpenFirstAccount: () -> Unit = {},
    val onCopyPreviousMonth: () -> Unit = {},
    val onOpenSpending: (YearMonth, String) -> Unit = { _, _ -> },
)

/**
 * The budgets page, stateless: a month head (month, currency, and the month's spent, budgeted
 * and left columns, with unbudgeted spending written under them) closed by the double rule,
 * then the ruled budget lines, then a ruled link to the month's spending by category. Capped
 * at 840dp and centred like the ledger.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(
    state: BudgetsUiState,
    actions: BudgetsActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val page = state.page
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                TopAppBar(
                    modifier = Modifier.widthIn(max = PAGE_MAX_WIDTH),
                    title = { Text(stringResource(R.string.budgets_title)) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
        floatingActionButton = {
            if (!state.isLoading && page.currencyCode != null && page.canCreateBudget) {
                InkStampFab(onClick = actions.onAddBudget, contentDescription = stringResource(R.string.budgets_add))
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = PAGE_MAX_WIDTH).fillMaxSize()) {
                when {
                    state.isLoading -> Unit
                    !page.hasAccounts || page.currencyCode == null || page.month == null -> EmptyPage(
                        title = stringResource(R.string.budgets_empty_accounts_title),
                        body = stringResource(R.string.budgets_empty_accounts_body),
                        actionLabel = stringResource(R.string.budgets_empty_accounts_action),
                        onAction = actions.onOpenFirstAccount,
                    )
                    else -> BudgetsPageContent(page, page.month, page.currencyCode, state.isError, actions)
                }
            }
        }
    }
}

@Composable
private fun BudgetsPageContent(
    page: BudgetsPage,
    month: YearMonth,
    currencyCode: String,
    isError: Boolean,
    actions: BudgetsActions,
) {
    val locale = currentLocale()
    val monthLabel = remember(month, locale) { monthLabel(month, locale) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val moneyWidth = minOf((maxWidth - PageMargin * 2) * MONEY_COLUMN_PHONE_SHARE, MONEY_COLUMN_MAX * fontScale)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item(key = "month", contentType = "month") {
                MonthBar(monthLabel, page.isCurrentMonth, actions)
            }
            if (page.currencies.size > 1) {
                item(key = "currencies", contentType = "currencies") {
                    CurrencyTabs(page.currencies, currencyCode, actions.onCurrencyChange)
                }
            }
            if (isError) {
                item(key = "error", contentType = "empty") {
                    EmptyPage(
                        title = stringResource(R.string.spending_error_title),
                        body = stringResource(R.string.spending_error_body),
                    )
                }
                return@LazyColumn
            }
            item(key = "head", contentType = "head") {
                MonthHead(page, currencyCode)
                DoubleRule()
            }

            item(key = "limits-head", contentType = "section") {
                SectionHead(
                    stringResource(R.string.budgets_section_limits),
                    moneyWidth = moneyWidth.takeIf { page.lines.isNotEmpty() },
                    trailing = null,
                )
            }
            if (page.lines.isEmpty()) {
                item(key = "limits-empty", contentType = "empty") {
                    val previousLabel = remember(month, locale) { monthLabel(month.minusMonths(1), locale) }
                    val canCopy = page.canCreateBudget && page.copyableFromPreviousMonth > 0
                    EmptyPage(
                        title = stringResource(R.string.budgets_empty_title, monthLabel),
                        body = stringResource(
                            if (page.canCreateBudget) R.string.budgets_empty_body else R.string.budgets_empty_archived_body,
                            currencyCode,
                        ),
                        // Copying last month's limits is the quicker start when there are any.
                        actionLabel = when {
                            canCopy -> pluralStringResource(
                                R.plurals.budgets_copy_previous,
                                page.copyableFromPreviousMonth,
                                page.copyableFromPreviousMonth,
                                previousLabel,
                            )
                            page.canCreateBudget -> stringResource(R.string.budgets_add)
                            else -> null
                        },
                        onAction = if (canCopy) actions.onCopyPreviousMonth else actions.onAddBudget,
                    )
                }
            } else {
                items(page.lines, key = { it.id }, contentType = { "line" }) { line ->
                    BudgetLineRow(line, currencyCode, moneyWidth, onClick = { actions.onEditBudget(line.id) })
                }
            }

            item(key = "spending-link", contentType = "link") {
                SpendingLink(monthLabel, currencyCode, onClick = { actions.onOpenSpending(month, currencyCode) })
            }
        }
    }
}

/**
 * A ruled line that opens the spending page on this month and currency: spending per category,
 * with shares, a trend and the entries behind each line.
 */
@Composable
private fun SpendingLink(monthLabel: String, currencyCode: String, onClick: () -> Unit) {
    val rule = Ledger.colors.ruleStrong
    val description = stringResource(R.string.a11y_budgets_open_spending, monthLabel, currencyCode)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .drawBehind {
                drawLine(rule, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(horizontal = PageMargin, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.budgets_open_spending),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = Ledger.colors.ruleStrong,
        )
    }
}

// region head

@Composable
private fun MonthBar(monthLabel: String, isCurrentMonth: Boolean, actions: BudgetsActions) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = actions.onPreviousMonth) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.budgets_month_previous),
            )
        }
        Text(
            text = monthLabel,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 132.dp).semantics { heading() },
        )
        IconButton(onClick = actions.onNextMonth) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.budgets_month_next),
            )
        }
        Spacer(Modifier.weight(1f))
        if (!isCurrentMonth) {
            TextButton(
                onClick = actions.onCurrentMonth,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.budgets_month_current)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrencyTabs(currencies: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(bottom = 8.dp),
    ) {
        currencies.forEach { code ->
            val description = stringResource(R.string.budgets_currency_show, code)
            RuledTab(
                selected = code == selected,
                onClick = { onSelect(code) },
                label = code,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

/**
 * The month head: ruled columns like the ledger head. Spent (every expense of the month in the
 * currency), and with budgets, Budgeted and Left: the limits minus what was spent in budgeted
 * categories. Spending in categories without a budget is written on its own line under the
 * columns instead of being taken from Left. When the budgets are over in total, the last column
 * says Over and its figure is red, so the state is in the words, not only the ink.
 */
@Composable
private fun MonthHead(page: BudgetsPage, currencyCode: String) {
    val hasBudgets = page.lines.isNotEmpty()
    val remaining = page.totalRemainingMinor
    val rule = Ledger.colors.rule
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            val columns = buildList {
                add(Triple(stringResource(R.string.budgets_head_spent), page.totalSpentMinor, false))
                if (hasBudgets) {
                    add(Triple(stringResource(R.string.budgets_head_budgeted), page.totalBudgetedMinor, false))
                    if (remaining < 0) {
                        add(Triple(stringResource(R.string.budgets_head_over), -remaining, true))
                    } else {
                        add(Triple(stringResource(R.string.budgets_head_left), remaining, false))
                    }
                }
            }
            columns.forEachIndexed { index, (label, minor, isOver) ->
                HeadColumn(
                    label = label,
                    minor = minor,
                    currencyCode = currencyCode,
                    isOver = isOver,
                    modifier = Modifier
                        .weight(1f)
                        .drawBehind {
                            if (index > 0) drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx())
                        },
                )
            }
            // A lone Spent column keeps the head's column width instead of stretching across it.
            if (columns.size == 1) Spacer(Modifier.weight(2f))
        }
        // Left counts budgeted categories only; what else was spent is written under the columns.
        if (hasBudgets && page.unbudgetedSpentMinor > 0) {
            val spoken = stringResource(
                R.string.a11y_budgets_unbudgeted,
                MoneyFormat.spokenSigned(LocalResources.current, page.unbudgetedSpentMinor, currencyCode),
            )
            Text(
                text = stringResource(
                    R.string.budgets_unbudgeted,
                    MoneyFormat.unsigned(page.unbudgetedSpentMinor, currencyCode),
                    currencyCode,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = spoken }
                    .padding(horizontal = PageMargin)
                    .padding(bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun HeadColumn(label: String, minor: Long, currencyCode: String, isOver: Boolean, modifier: Modifier) {
    val spoken = stringResource(
        R.string.a11y_budgets_head,
        label,
        MoneyFormat.spokenSigned(LocalResources.current, minor, currencyCode),
    )
    val color = if (isOver) Ledger.colors.moneyOut else Ledger.colors.moneyIn
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.End,
    ) {
        ColumnHead(
            text = label,
            color = if (isOver) Ledger.colors.moneyOut else Ledger.colors.ruleStrong,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        FitWidth(Modifier.fillMaxWidth()) {
            RollingFigures(text = MoneyFormat.unsigned(minor, currencyCode), style = Ledger.type.balance, color = color)
        }
        Text(currencyCode, style = Ledger.type.currency, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// endregion

// region lines

/** Draws the money column's left rule down a row, as on the ledger. */
private fun Modifier.moneyColumnRule(color: Color, moneyWidth: Dp, layoutDirection: LayoutDirection) = drawBehind {
    val x = size.width - PageMargin.toPx() - moneyWidth.toPx() - PageMargin.toPx() / 2
    val atX = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
    drawLine(color, Offset(atX, 0f), Offset(atX, size.height), 1.dp.toPx())
}

/** A section head in the day-head style: Title Small SemiBold over one rule-green rule. */
@Composable
private fun SectionHead(title: String, moneyWidth: Dp?, trailing: String?) {
    val rule = Ledger.colors.ruleStrong
    val columnRule = Ledger.colors.rule
    val layoutDirection = LocalLayoutDirection.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (moneyWidth != null) Modifier.moneyColumnRule(columnRule, moneyWidth, layoutDirection) else Modifier)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .semantics(mergeDescendants = true) { heading() }
            .padding(horizontal = PageMargin)
            .padding(top = 24.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Text(trailing, style = Ledger.type.currency, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * One budget, one ruled line. Left: the category, the progress rule, and what is left or how
 * far over. Money column: what was spent, with the limit below it. Over budget, the spent
 * figure, the rule and the status line turn ledger red and the status says "Over by", so the
 * state never rests on colour alone.
 */
@Composable
private fun BudgetLineRow(line: BudgetLine, currencyCode: String, moneyWidth: Dp, onClick: () -> Unit) {
    val rule = Ledger.colors.rule
    val layoutDirection = LocalLayoutDirection.current
    val resources = LocalResources.current
    val spent = MoneyFormat.spokenSigned(resources, line.spentMinor, currencyCode)
    val limit = MoneyFormat.spokenSigned(resources, line.limitMinor, currencyCode)
    val name = if (line.isCategoryArchived) {
        stringResource(R.string.budget_line_archived, line.categoryName)
    } else {
        line.categoryName
    }
    val spoken = if (line.isOverBudget) {
        stringResource(
            R.string.a11y_budget_line_over,
            name,
            spent,
            limit,
            MoneyFormat.spokenSigned(resources, -line.remainingMinor, currencyCode),
        )
    } else {
        stringResource(
            R.string.a11y_budget_line,
            name,
            spent,
            limit,
            MoneyFormat.spokenSigned(resources, line.remainingMinor, currencyCode),
        )
    }
    val red = Ledger.colors.moneyOut
    val editLabel = stringResource(R.string.a11y_edit_budget)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClickLabel = editLabel, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                // clearAndSetSemantics also clears clickable's action; restore it with its label.
                onClick(label = editLabel) {
                    onClick()
                    true
                }
            }
            .moneyColumnRule(rule, moneyWidth, layoutDirection)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(horizontal = PageMargin, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(end = PageMargin)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = CategoryIcons.forKey(line.categoryIconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ProgressRule(
                spentMinor = line.spentMinor,
                limitMinor = line.limitMinor,
                isOver = line.isOverBudget,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            )
            Text(
                text = if (line.isOverBudget) {
                    stringResource(R.string.budget_line_over, MoneyFormat.unsigned(-line.remainingMinor, currencyCode), currencyCode)
                } else {
                    stringResource(R.string.budget_line_left, MoneyFormat.unsigned(line.remainingMinor, currencyCode), currencyCode)
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (line.isOverBudget) FontWeight.Medium else null,
                color = if (line.isOverBudget) red else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(Modifier.width(moneyWidth), horizontalAlignment = Alignment.End) {
            FitWidth(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = MoneyFormat.unsigned(line.spentMinor, currencyCode),
                        style = Ledger.type.amount,
                        color = if (line.isOverBudget) red else Ledger.colors.moneyIn,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = currencyCode,
                        style = Ledger.type.currency,
                        color = if (line.isOverBudget) red else Ledger.colors.moneyIn,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            FitWidth(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Text(
                    text = stringResource(R.string.budget_line_of, MoneyFormat.unsigned(line.limitMinor, currencyCode)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The progress of one budget as a rule: a hairline track with a 4dp bar of faded ink laid on it
 * up to the spent share. Over budget the bar runs the full width in ledger red, and a short ink
 * tick stands where the limit fell, so the overshoot reads as length past the mark. The share is
 * a `Float` only here, at the drawing edge, from the two `Long` amounts; no money is stored as
 * one. RTL draws from the right.
 */
@Composable
private fun ProgressRule(spentMinor: Long, limitMinor: Long, isOver: Boolean, modifier: Modifier = Modifier) {
    val track = Ledger.colors.rule
    val fill = if (isOver) Ledger.colors.moneyOut else MaterialTheme.colorScheme.onSurfaceVariant
    val tick = MaterialTheme.colorScheme.onSurface
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.height(10.dp)) {
        fun x(share: Float) = if (rtl) size.width * (1f - share) else size.width * share
        val mid = size.height / 2
        drawLine(track, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        if (limitMinor <= 0) return@Canvas
        val share = if (isOver) 1f else (spentMinor.toFloat() / limitMinor.toFloat()).coerceIn(0f, 1f)
        if (share > 0f) drawLine(fill, Offset(x(0f), mid), Offset(x(share), mid), 4.dp.toPx())
        if (isOver && spentMinor > 0) {
            val limitAt = x(limitMinor.toFloat() / spentMinor.toFloat())
            drawLine(tick, Offset(limitAt, 0f), Offset(limitAt, size.height), 1.5.dp.toPx())
        }
    }
}

// endregion

/** "December 2026", in the locale's own order and stand-alone month form. */
internal fun monthLabel(month: YearMonth, locale: Locale): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMy")
    return DateTimeFormatter.ofPattern(pattern, locale).format(month)
}
