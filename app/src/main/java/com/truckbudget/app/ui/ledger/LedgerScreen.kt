package com.truckbudget.app.ui.ledger

import android.text.format.DateFormat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.InkStampFab
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.rememberRuleInProgress
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The money column. On a phone it takes [MONEY_COLUMN_PHONE_SHARE] of the row, as it always
 * has; on wider pages it stops growing at [MONEY_COLUMN_MAX] (scaled with the font size), so the
 * figures stay next to their entries instead of drifting to the far edge.
 */
private const val MONEY_COLUMN_PHONE_SHARE = 0.40f
private val MONEY_COLUMN_MAX = 200.dp

/** The widest the ruled page grows: head, double rule, day heads and rows. */
private val PAGE_MAX_WIDTH = 840.dp

/** Ledger head columns: wide enough to read as one head, never stretched across a tablet. */
private val HEAD_COLUMN_MIN = 156.dp
private val HEAD_COLUMN_MAX = 240.dp

/** Share of the width a head column takes when the head has to scroll: a fourth column peeks. */
private const val HEAD_SCROLL_COLUMNS = 3.25f

/**
 * The ledger page, stateless: the head of balances, the double rule, and the entries ruled by
 * day. [ruleInId] names an entry that has just been written; it rules in, then
 * [onRuleInFinished] fires.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(
    state: LedgerUiState,
    ruleInId: Long?,
    onRuleInFinished: () -> Unit,
    onAddEntry: () -> Unit,
    onEntryClick: (Long) -> Unit,
    onOpenFirstAccount: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            // The bar shares the page's cap so the title lines up with the ruled block on wide
            // screens; its colour is the paper's, so the narrower bar leaves no seam.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            TopAppBar(
                modifier = Modifier.widthIn(max = PAGE_MAX_WIDTH),
                title = { Text(stringResource(R.string.ledger_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
            }
        },
        floatingActionButton = {
            if (state.hasAccounts) {
                InkStampFab(
                    onClick = onAddEntry,
                    contentDescription = stringResource(R.string.ledger_add_entry),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        // The paper fills the screen; the ruled block is capped and centred so that, on a wide
        // page, every figure stays within reach of its entry. Phones are narrower than the cap.
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = PAGE_MAX_WIDTH).fillMaxSize()) {
            when {
                state.isLoading -> Unit
                !state.hasAccounts -> EmptyPage(
                    title = stringResource(R.string.ledger_empty_accounts_title),
                    body = stringResource(R.string.ledger_empty_accounts_body),
                    actionLabel = stringResource(R.string.ledger_empty_accounts_action),
                    onAction = onOpenFirstAccount,
                )
                else -> {
                    LedgerHead(state.accounts)
                    DoubleRule()
                    if (!state.hasEntries) {
                        EmptyPage(
                            title = stringResource(R.string.ledger_empty_entries_title),
                            body = stringResource(R.string.ledger_empty_entries_body),
                        )
                    } else {
                        LedgerEntries(
                            state = state,
                            ruleInId = ruleInId,
                            onRuleInFinished = onRuleInFinished,
                            onEntryClick = onEntryClick,
                            listState = listState,
                        )
                    }
                }
            }
        }
        }
    }
}

// region head

/**
 * One ruled column per active account, each between [HEAD_COLUMN_MIN] and [HEAD_COLUMN_MAX]
 * wide. When every column fits at the minimum, they share the width (up to the maximum) and the
 * head stands still. Otherwise the head scrolls sideways, with columns sized so about three and
 * a quarter show: the next account peeks at the edge.
 */
@Composable
private fun LedgerHead(accounts: List<HeadAccount>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = accounts.size.coerceAtLeast(1)
        val scrolls = HEAD_COLUMN_MIN * count > maxWidth
        val columnWidth: Dp = if (scrolls) {
            maxWidth / HEAD_SCROLL_COLUMNS
        } else {
            minOf(maxWidth / count, HEAD_COLUMN_MAX)
        }
        val rule = Ledger.colors.rule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrolls) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        ) {
            accounts.forEachIndexed { index, account ->
                HeadColumn(
                    account = account,
                    modifier = Modifier
                        .width(columnWidth)
                        .drawBehind {
                            if (index > 0) {
                                drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx())
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun HeadColumn(account: HeadAccount, modifier: Modifier = Modifier) {
        val figure = MoneyFormat.signed(account.balanceMinor, account.currencyCode)
    val spoken = stringResource(
        R.string.a11y_head_account,
        account.name,
        MoneyFormat.spokenSigned(LocalResources.current, account.balanceMinor, account.currencyCode),
    )
    val color = if (account.balanceMinor < 0) Ledger.colors.moneyOut else Ledger.colors.moneyIn
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.End,
    ) {
        ColumnHead(text = account.name, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        FitWidth(Modifier.fillMaxWidth()) {
            RollingFigures(text = figure, style = Ledger.type.balance, color = color)
        }
        Text(
            text = account.currencyCode,
            style = Ledger.type.currency,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region entries

@Composable
private fun LedgerEntries(
    state: LedgerUiState,
    ruleInId: Long?,
    onRuleInFinished: () -> Unit,
    onEntryClick: (Long) -> Unit,
    listState: LazyListState,
) {
    val keys = remember(state.days) {
        buildList {
            state.days.forEach { day ->
                add(dayKey(day.epochDay))
                day.entries.forEach { add(it.id) }
            }
        }
    }
    // A newly written entry may land above the first visible line; bring it into view.
    LaunchedEffect(ruleInId, keys) {
        val index = ruleInId?.let(keys::indexOf) ?: -1
        if (index < 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (!visible) listState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    val reduceMotion = Ledger.reduceMotion
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val moneyWidth = minOf((maxWidth - PageMargin * 2) * MONEY_COLUMN_PHONE_SHARE, MONEY_COLUMN_MAX * fontScale)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        state.days.forEach { day ->
            item(key = dayKey(day.epochDay), contentType = "day") {
                DayHead(day, state.currentYear, moneyWidth)
            }
            items(day.entries, key = { it.id }, contentType = { "entry" }) { row ->
                EntryLine(
                    row = row,
                    moneyWidth = moneyWidth,
                    ruleIn = row.id == ruleInId,
                    onRuleInFinished = onRuleInFinished,
                    onClick = { onEntryClick(row.id) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = if (reduceMotion) null else tween(220),
                    ),
                )
            }
        }
    }
    }
}

private fun dayKey(epochDay: Long) = "day-$epochDay"

/** Draws the money column's left rule down a row, so the rows together make one column. */
private fun Modifier.moneyColumnRule(color: Color, moneyWidth: Dp, layoutDirection: LayoutDirection) = drawBehind {
    // Midway between the entry text's end padding and the money column.
    val x = size.width - PageMargin.toPx() - moneyWidth.toPx() - PageMargin.toPx() / 2
    val atX = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
    drawLine(color, Offset(atX, 0f), Offset(atX, size.height), 1.dp.toPx())
}

@Composable
private fun DayHead(day: DaySection, currentYear: Int, moneyWidth: Dp) {
    val locale = currentLocale()
    val date = remember(day.epochDay, currentYear, locale) { dayLabel(day.epochDay, currentYear, locale) }
    val label = when (day.relativeDay) {
        RelativeDay.TODAY -> stringResource(R.string.day_head_relative, stringResource(R.string.day_today), date)
        RelativeDay.YESTERDAY ->
            stringResource(R.string.day_head_relative, stringResource(R.string.day_yesterday), date)
        RelativeDay.OTHER -> date
    }
    val resources = LocalResources.current
    val spokenNets = day.nets.joinToString { MoneyFormat.spokenSigned(resources, it.minor, it.currencyCode) }
    val spoken = if (day.nets.isEmpty()) label else stringResource(R.string.a11y_day_net, label, spokenNets)
    val rule = Ledger.colors.ruleStrong
    val columnRule = Ledger.colors.rule
    val layoutDirection = LocalLayoutDirection.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .moneyColumnRule(columnRule, moneyWidth, layoutDirection)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .clearAndSetSemantics {
                heading()
                contentDescription = spoken
            }
            .padding(horizontal = PageMargin)
            .padding(top = 20.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f).padding(end = PageMargin),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Column(
            modifier = Modifier.width(moneyWidth),
            horizontalAlignment = Alignment.End,
        ) {
            day.nets.forEach { net ->
                AmountLine(
                    figure = MoneyFormat.signed(net.minor, net.currencyCode),
                    currencyCode = net.currencyCode,
                    color = if (net.minor < 0) Ledger.colors.moneyOut else MaterialTheme.colorScheme.onSurfaceVariant,
                    small = true,
                )
            }
        }
    }
}

@Composable
private fun EntryLine(
    row: EntryRow,
    moneyWidth: Dp,
    ruleIn: Boolean,
    onRuleInFinished: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress by rememberRuleInProgress(play = ruleIn, onFinished = onRuleInFinished)
    val rule = Ledger.colors.rule
    val ink = Ledger.colors.ruleStrong
    val layoutDirection = LocalLayoutDirection.current
    val spoken = entryDescription(row)
    val settle = with(LocalDensity.current) { 6.dp.toPx() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = stringResource(R.string.a11y_edit_entry), onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .moneyColumnRule(rule, moneyWidth, layoutDirection)
            .drawBehind {
                // The hairline under the entry. While ruling in it draws left to right in the
                // stronger rule ink, then rests as a hairline.
                val y = size.height - 0.5.dp.toPx()
                val width = size.width * progress
                val startX = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                val color = if (progress < 1f) ink else rule
                drawLine(color, Offset(startX, y), Offset(startX + width, y), 1.dp.toPx())
            }
            .padding(horizontal = PageMargin, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        EntryText(row, Modifier.weight(1f).padding(end = PageMargin))
        Column(
            modifier = Modifier
                .width(moneyWidth)
                .graphicsLayer {
                    alpha = 0.35f + 0.65f * progress
                    translationY = (1f - progress) * settle
                },
            horizontalAlignment = Alignment.End,
        ) {
            EntryAmount(row)
        }
    }
}

@Composable
private fun EntryText(row: EntryRow, modifier: Modifier = Modifier) {
    val isTransfer = row.type == TransactionType.TRANSFER
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!isTransfer) {
                Icon(
                    imageVector = CategoryIcons.forKey(row.categoryIconKey),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = if (isTransfer) {
                    stringResource(R.string.entry_transfer_title, row.targetAccountName.orEmpty())
                } else {
                    row.categoryName.orEmpty()
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (isTransfer) Ledger.colors.transfer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!row.note.isNullOrBlank()) {
            Text(
                text = row.note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = row.accountName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun EntryAmount(row: EntryRow) {
    when (row.type) {
        TransactionType.EXPENSE -> AmountLine(
            figure = MoneyFormat.MINUS + MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
            currencyCode = row.currencyCode,
            color = Ledger.colors.moneyOut,
        )
        TransactionType.INCOME -> AmountLine(
            figure = MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
            currencyCode = row.currencyCode,
            color = Ledger.colors.moneyIn,
        )
        TransactionType.TRANSFER -> {
            val targetMinor = row.targetAmountMinor
            val targetCode = row.targetCurrencyCode
            if (row.isCrossCurrencyTransfer && targetMinor != null && targetCode != null) {
                AmountLine(
                    figure = MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
                    currencyCode = row.currencyCode,
                    color = Ledger.colors.transfer,
                )
                AmountLine(
                    figure = MoneyFormat.ARROW + " " + MoneyFormat.unsigned(targetMinor, targetCode),
                    currencyCode = targetCode,
                    color = Ledger.colors.transfer,
                )
            } else {
                AmountLine(
                    figure = MoneyFormat.ARROW + " " + MoneyFormat.unsigned(row.amountMinor, row.currencyCode),
                    currencyCode = row.currencyCode,
                    color = Ledger.colors.transfer,
                )
            }
        }
    }
}

/** A figure in the money column with its currency code set small after it. */
@Composable
private fun AmountLine(figure: String, currencyCode: String, color: Color, small: Boolean = false) {
    FitWidth(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = figure,
                style = if (small) MaterialTheme.typography.bodyMedium else Ledger.type.amount,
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
}

@Composable
private fun entryDescription(row: EntryRow): String {
    val resources = LocalResources.current
    return when (row.type) {
        TransactionType.TRANSFER -> {
            val sent = MoneyFormat.spokenSigned(resources, row.amountMinor, row.currencyCode)
            val targetMinor = row.targetAmountMinor
            val targetCode = row.targetCurrencyCode
            if (row.isCrossCurrencyTransfer && targetMinor != null && targetCode != null) {
                stringResource(
                    R.string.a11y_entry_transfer_fx,
                    sent,
                    row.accountName,
                    row.targetAccountName.orEmpty(),
                    MoneyFormat.spokenSigned(resources, targetMinor, targetCode),
                )
            } else {
                stringResource(R.string.a11y_entry_transfer, sent, row.accountName, row.targetAccountName.orEmpty())
            }
        }
        else -> {
            val signed = if (row.type == TransactionType.EXPENSE) -row.amountMinor else row.amountMinor
            val amount = MoneyFormat.spokenSigned(resources, signed, row.currencyCode)
            val title = row.categoryName.orEmpty()
            if (row.note.isNullOrBlank()) {
                stringResource(R.string.a11y_entry, amount, title, row.accountName)
            } else {
                stringResource(R.string.a11y_entry_note, amount, title, row.accountName, row.note)
            }
        }
    }
}

/** "Sat 12 Dec", with the year only when it is not the current one. */
internal fun dayLabel(epochDay: Long, currentYear: Int, locale: Locale): String {
    val date = LocalDate.ofEpochDay(epochDay)
    val skeleton = if (date.year == currentYear) "EEEdMMM" else "EEEdMMMy"
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}

// endregion
