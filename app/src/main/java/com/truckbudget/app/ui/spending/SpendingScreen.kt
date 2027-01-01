package com.truckbudget.app.ui.spending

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.domain.service.BucketSize
import com.truckbudget.app.domain.service.CategoryShare
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RangePickerDialog
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.PeriodAction
import com.truckbudget.app.ui.common.PeriodBar
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.RuledTabRow
import com.truckbudget.app.ui.common.columnStartRule
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.ledger.moneyColumnRule
import com.truckbudget.app.ui.ledger.moneyColumnWidth
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** The widest the ruled page grows, as on the ledger and Budgets. */
private val PAGE_MAX_WIDTH = 840.dp

/** What the spending page can ask of its owner. */
@Immutable
data class SpendingActions(
    val onSelectKind: (PeriodKind) -> Unit = {},
    val onSelectCustomRange: (LocalDate, LocalDate) -> Unit = { _, _ -> },
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onCurrent: () -> Unit = {},
    val onCurrencyChange: (String) -> Unit = {},
    val onOpenCategory: (categoryId: Long) -> Unit = {},
    val onOpenFirstAccount: () -> Unit = {},
    val onExport: () -> Unit = {},
)

/**
 * The spending page, stateless. The period tabs and the period bar, currency tabs when there
 * is more than one currency, a head with what was spent and how many entries, closed by the
 * double rule; then the trend strip and one ruled line per category, largest first, each with
 * its amount, its share of the total as a ruled bar and a percentage, and, in a month, whether
 * it went over its budget. A line opens the entries behind it. Capped at 840dp and centred.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpendingScreen(
    state: SpendingUiState,
    actions: SpendingActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var pickingRange by rememberSaveable { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                TopAppBar(
                    modifier = Modifier.widthIn(max = PAGE_MAX_WIDTH),
                    title = { Text(stringResource(R.string.spending_title)) },
                    actions = {
                        if (state.page?.currencyCode != null) {
                            IconButton(onClick = { exporting = true }) {
                                Icon(
                                    Icons.Outlined.FileDownload,
                                    contentDescription = stringResource(R.string.spending_export),
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = PAGE_MAX_WIDTH).fillMaxSize()) {
                val page = state.page
                when {
                    state.isLoading || page == null -> Unit
                    !page.hasAccounts || page.currencyCode == null -> EmptyPage(
                        title = stringResource(R.string.spending_empty_accounts_title),
                        body = stringResource(R.string.spending_empty_accounts_body),
                        actionLabel = stringResource(R.string.budgets_empty_accounts_action),
                        onAction = actions.onOpenFirstAccount,
                    )
                    else -> SpendingContent(
                        page = page,
                        currencyCode = page.currencyCode,
                        actions = actions.copy(
                            onSelectKind = { kind ->
                                if (kind == PeriodKind.CUSTOM) pickingRange = true else actions.onSelectKind(kind)
                            },
                        ),
                        onPickRange = { pickingRange = true },
                    )
                }
                if (exporting && page?.currencyCode != null) {
                    ExportDialog(
                        periodLabel = periodLabel(page.period),
                        currencyCode = page.currencyCode,
                        onConfirm = {
                            exporting = false
                            actions.onExport()
                        },
                        onDismiss = { exporting = false },
                    )
                }
                if (pickingRange && page != null) {
                    RangePickerDialog(
                        initialStartEpochDay = page.period.startEpochDay,
                        initialEndEpochDay = page.period.endEpochDay,
                        onConfirm = { start, end ->
                            pickingRange = false
                            actions.onSelectCustomRange(start, end)
                        },
                        onDismiss = { pickingRange = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun periodLabel(period: DatePeriod): String =
    SpendingFormat.periodLabel(period, currentLocale()) ?: stringResource(R.string.spending_all_time)

/** Says what the file will hold before a place is picked: it is more than the page adds up. */
@Composable
private fun ExportDialog(periodLabel: String, currencyCode: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = Ledger.colors.slip,
        title = { Text(stringResource(R.string.spending_export_title)) },
        text = { Text(stringResource(R.string.spending_export_body, currencyCode, periodLabel)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.spending_export_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun SpendingContent(
    page: SpendingPage,
    currencyCode: String,
    actions: SpendingActions,
    onPickRange: () -> Unit,
) {
    val periodLabel = periodLabel(page.period)
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val moneyWidth = moneyColumnWidth(maxWidth, fontScale)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "kinds", contentType = "kinds") {
                PeriodTabs(page.period.kind, actions.onSelectKind)
            }
            item(key = "period", contentType = "period") {
                SpendingPeriodBar(page, periodLabel, actions, onPickRange)
            }
            if (page.currencies.size > 1) {
                item(key = "currencies", contentType = "currencies") {
                    CurrencyTabs(page.currencies, currencyCode, actions.onCurrencyChange)
                }
            }
            // Totals that could not be read are never shown as zero.
            if (!page.isError) {
                item(key = "head", contentType = "head") {
                    SpendingHead(page, currencyCode)
                    DoubleRule()
                }
            }
            when {
                page.isError -> item(key = "error", contentType = "empty") {
                    EmptyPage(
                        title = stringResource(R.string.spending_error_title),
                        body = stringResource(R.string.spending_error_body),
                    )
                }
                page.report.isEmpty -> item(key = "empty", contentType = "empty") {
                    EmptyPage(
                        title = stringResource(R.string.spending_empty_title, periodLabel),
                        body = stringResource(R.string.spending_empty_body, currencyCode),
                    )
                }
                else -> {
                    val trend = page.trend
                    if (trend != null) {
                        item(key = "trend-head", contentType = "section") {
                            SectionHead(
                                title = stringResource(R.string.spending_section_trend),
                                trailing = stringResource(
                                    when (trend.size) {
                                        BucketSize.DAY -> R.string.spending_trend_per_day
                                        BucketSize.WEEK -> R.string.spending_trend_per_week
                                        BucketSize.MONTH -> R.string.spending_trend_per_month
                                        BucketSize.YEAR -> R.string.spending_trend_per_year
                                    },
                                ),
                                moneyWidth = null,
                            )
                        }
                        item(key = "trend", contentType = "trend") {
                            TrendStrip(trend, page.period, periodLabel, currencyCode, page.today)
                        }
                    }
                    item(key = "categories-head", contentType = "section") {
                        SectionHead(
                            title = stringResource(R.string.spending_section_categories),
                            trailing = currencyCode,
                            moneyWidth = moneyWidth,
                        )
                    }
                    items(page.report.categories, key = { it.categoryId }, contentType = { "category" }) { share ->
                        CategoryLine(
                            share = share,
                            currencyCode = currencyCode,
                            showsBudget = page.showsBudgets,
                            moneyWidth = moneyWidth,
                            onClick = { actions.onOpenCategory(share.categoryId) },
                        )
                    }
                }
            }
        }
    }
}

// region period

/** The kinds of period on one line, which scrolls sideways where they do not all fit. */
@Composable
private fun PeriodTabs(selected: PeriodKind, onSelect: (PeriodKind) -> Unit) {
    val tabs = rememberLazyListState()
    val reduceMotion = Ledger.reduceMotion
    // Only this line moves. A bring-into-view request would also scroll the page to the tabs.
    LaunchedEffect(selected) {
        val layout = snapshotFlow { tabs.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val end = layout.viewportEndOffset - layout.afterContentPadding
        val isWhole = layout.visibleItemsInfo.any { it.index == selected.ordinal && it.offset >= 0 && it.offset + it.size <= end }
        when {
            isWhole -> Unit
            reduceMotion -> tabs.scrollToItem(selected.ordinal)
            else -> tabs.animateScrollToItem(selected.ordinal)
        }
    }
    LazyRow(
        state = tabs,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = PageMargin),
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) {
        items(PeriodKind.entries, key = { it.name }) { kind ->
            RuledTab(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                label = stringResource(kind.labelRes),
                compact = true,
            )
        }
    }
}

private val PeriodKind.labelRes: Int
    get() = when (this) {
        PeriodKind.DAY -> R.string.spending_period_day
        PeriodKind.WEEK -> R.string.spending_period_week
        PeriodKind.MONTH -> R.string.spending_period_month
        PeriodKind.YEAR -> R.string.spending_period_year
        PeriodKind.ALL_TIME -> R.string.spending_period_all
        PeriodKind.CUSTOM -> R.string.spending_period_custom
    }

/** What "back to now" says for each kind of period. */
private val PeriodKind.currentRes: Int
    get() = when (this) {
        PeriodKind.DAY -> R.string.spending_current_day
        PeriodKind.WEEK -> R.string.spending_current_week
        PeriodKind.MONTH -> R.string.budgets_month_current
        PeriodKind.YEAR -> R.string.spending_current_year
        PeriodKind.ALL_TIME, PeriodKind.CUSTOM -> R.string.spending_current_range
    }

/** All time has nowhere to move. A custom range's name opens the range picker again. */
@Composable
private fun SpendingPeriodBar(page: SpendingPage, periodLabel: String, actions: SpendingActions, onPickRange: () -> Unit) {
    PeriodBar(
        label = periodLabel,
        previous = PeriodAction(stringResource(R.string.spending_period_previous), actions.onPrevious).takeIf { page.canMove },
        next = PeriodAction(stringResource(R.string.spending_period_next), actions.onNext).takeIf { page.canMove },
        back = PeriodAction(stringResource(page.period.kind.currentRes), actions.onCurrent)
            .takeIf { page.canMove && !page.isCurrentPeriod },
        pick = PeriodAction(stringResource(R.string.spending_range_change), onPickRange)
            .takeIf { page.period is DatePeriod.Custom },
    )
}

@Composable
private fun CurrencyTabs(currencies: List<String>, selected: String, onSelect: (String) -> Unit) {
    RuledTabRow(Modifier.padding(horizontal = PageMargin).padding(bottom = 4.dp)) {
        currencies.forEach { code ->
            val description = stringResource(R.string.spending_currency_show, code)
            RuledTab(
                selected = code == selected,
                onClick = { onSelect(code) },
                label = code,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

// endregion

// region head

/**
 * Ruled columns like the ledger head: SPENT (every expense of the period in the currency) and
 * ENTRIES. Figures are right-aligned and shrink to fit.
 */
@Composable
private fun SpendingHead(page: SpendingPage, currencyCode: String) {
    val rule = Ledger.colors.rule
    val resources = LocalResources.current
    val total = page.report.totalMinor
    val spentSpoken = stringResource(
        R.string.a11y_budgets_head,
        stringResource(R.string.spending_head_spent),
        MoneyFormat.spokenSigned(resources, total, currencyCode),
    )
    val entries = page.report.entryCount
    val entriesSpoken = pluralStringResource(R.plurals.spending_entries, entries, entries)
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        HeadColumn(
            label = stringResource(R.string.spending_head_spent),
            figure = MoneyFormat.unsigned(total, currencyCode),
            unit = currencyCode,
            spoken = spentSpoken,
            modifier = Modifier.weight(1f),
        )
        HeadColumn(
            label = stringResource(R.string.spending_head_entries),
            figure = entries.toString(),
            unit = null,
            spoken = entriesSpoken,
            modifier = Modifier
                .weight(1f)
                .columnStartRule(rule),
        )
        // Two columns keep the head's column width instead of stretching across it.
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun HeadColumn(label: String, figure: String, unit: String?, spoken: String, modifier: Modifier) {
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.End,
    ) {
        ColumnHead(text = label, shrinks = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        FitWidth(Modifier.fillMaxWidth()) {
            RollingFigures(text = figure, style = Ledger.type.balance, color = Ledger.colors.moneyIn)
        }
        Text(
            text = unit ?: " ",
            style = Ledger.type.currency,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region lines

/** A section head in the day-head style: Title Small SemiBold over one rule-green rule. */
@Composable
private fun SectionHead(title: String, trailing: String?, moneyWidth: Dp?) {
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
 * One category, one ruled line. Left: the icon and name, a share rule as long as the
 * category's part of the period's spending, and the number of entries. Money column: the amount
 * and its percentage. Over budget (months only), the amount, the rule and a written "Over budget
 * by" line turn ledger red, so the state never rests on colour alone. The whole line opens the
 * entries behind it.
 */
@Composable
private fun CategoryLine(
    share: CategoryShare,
    currencyCode: String,
    showsBudget: Boolean,
    moneyWidth: Dp,
    onClick: () -> Unit,
) {
    val locale = currentLocale()
    val resources = LocalResources.current
    val rule = Ledger.colors.rule
    val red = Ledger.colors.moneyOut
    val layoutDirection = LocalLayoutDirection.current
    val isOver = showsBudget && share.isOverBudget
    val name = if (share.isCategoryArchived) {
        stringResource(R.string.budget_line_archived, share.categoryName)
    } else {
        share.categoryName
    }
    val percent = SpendingFormat.share(share.shareTenths, share.isBelowShownPrecision, locale)
    val entries = pluralStringResource(R.plurals.spending_entries, share.entryCount, share.entryCount)
    val amountSpoken = MoneyFormat.spokenSigned(resources, share.totalMinor, currencyCode)
    val spoken = if (isOver) {
        stringResource(
            R.string.a11y_spending_line_over,
            name,
            amountSpoken,
            percent,
            entries,
            MoneyFormat.spokenSigned(resources, share.overBudgetMinor, currencyCode),
        )
    } else {
        stringResource(R.string.a11y_spending_line, name, amountSpoken, percent, entries)
    }
    val openLabel = stringResource(R.string.a11y_spending_open_category)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClickLabel = openLabel, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                // clearAndSetSemantics also clears clickable's action; restore it with its label.
                onClick(label = openLabel) {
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
                    imageVector = CategoryIcons.forKey(share.categoryIconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = name,
                    // A long name breaks at a syllable where a large font leaves no room for it.
                    style = MaterialTheme.typography.bodyLarge.copy(hyphens = Hyphens.Auto),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ShareRule(
                shareTenths = share.shareTenths,
                isBelowShownPrecision = share.isBelowShownPrecision,
                isOver = isOver,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            )
            Text(
                text = entries,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isOver) {
                Text(
                    text = stringResource(
                        R.string.spending_line_over,
                        MoneyFormat.unsigned(share.overBudgetMinor, currencyCode),
                        currencyCode,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = red,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Column(Modifier.width(moneyWidth), horizontalAlignment = Alignment.End) {
            val color = if (isOver) red else Ledger.colors.moneyIn
            FitWidth(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = MoneyFormat.unsigned(share.totalMinor, currencyCode),
                        style = Ledger.type.amount,
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = currencyCode,
                        style = Ledger.type.currency,
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            FitWidth(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Text(
                    text = percent,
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
 * A category's share as a rule: a hairline track with a 4dp bar of faded ink laid on it, as long
 * as the share. A share too small to see still gets a 2dp stub, so no spending reads as none.
 * The length is a `Float` only here, at the drawing edge, from the integer tenths of a percent.
 * RTL draws from the right.
 */
@Composable
private fun ShareRule(shareTenths: Int, isBelowShownPrecision: Boolean, isOver: Boolean, modifier: Modifier = Modifier) {
    val track = Ledger.colors.rule
    val fill = if (isOver) Ledger.colors.moneyOut else MaterialTheme.colorScheme.onSurfaceVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.height(10.dp)) {
        val mid = size.height / 2
        drawLine(track, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        val fraction = shareTenths / 1000f
        val length = maxOf(size.width * fraction, if (shareTenths > 0 || isBelowShownPrecision) 2.dp.toPx() else 0f)
        if (length <= 0f) return@Canvas
        val (from, to) = if (rtl) size.width to size.width - length else 0f to length
        drawLine(fill, Offset(from, mid), Offset(to, mid), 4.dp.toPx())
    }
}

// endregion
