package com.truckbudget.app.ui.ledger

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.InkStampFab
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.columnStartRule
import com.truckbudget.app.ui.theme.Ledger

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
 * [onRuleInFinished] fires. While a search is open, its panel takes the place of the head and
 * only the entries found are ruled below; the back gesture returns to the whole ledger.
 * Repeating entries that have come due wait above the newest day; [writtenInId] is one of them
 * just written in, which rules in without the page scrolling to it.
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
    searchActions: LedgerSearchActions = LedgerSearchActions(),
    recurringActions: RecurringActions = RecurringActions(),
    writtenInId: Long? = null,
    onWrittenInFinished: () -> Unit = {},
) {
    var showsRepeating by rememberSaveable { mutableStateOf(false) }
    // Without an active account the page only says how to open one.
    val search = state.search.takeIf { state.hasAccounts }
    BackHandler(enabled = search != null, onBack = searchActions.onClose)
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
                title = {
                    Text(stringResource(if (search == null) R.string.ledger_title else R.string.search_title))
                },
                navigationIcon = {
                    if (search != null) {
                        IconButton(onClick = searchActions.onClose) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.search_close),
                            )
                        }
                    }
                },
                actions = {
                    if (search == null && state.hasAccounts && state.repeating.isNotEmpty()) {
                        IconButton(onClick = { showsRepeating = true }) {
                            Icon(Icons.Outlined.EventRepeat, contentDescription = stringResource(R.string.repeat_title))
                        }
                    }
                    if (search == null && state.hasAccounts && state.hasEntries) {
                        IconButton(onClick = searchActions.onOpen) {
                            Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.search_title))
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
        floatingActionButton = {
            // A new entry might not match the search, so it is written from the whole ledger.
            if (state.hasAccounts && search == null) {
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
        Column(
            Modifier
                .widthIn(max = PAGE_MAX_WIDTH)
                .fillMaxSize()
                // The last results must scroll clear of the keyboard.
                .then(if (search != null) Modifier.imePadding() else Modifier),
        ) {
            when {
                state.isLoading -> Unit
                !state.hasAccounts -> EmptyPage(
                    title = stringResource(R.string.ledger_empty_accounts_title),
                    body = stringResource(R.string.ledger_empty_accounts_body),
                    actionLabel = stringResource(R.string.ledger_empty_accounts_action),
                    onAction = onOpenFirstAccount,
                )
                search != null -> {
                    LedgerSearchPanel(search, searchActions.onChange)
                    DoubleRule()
                    SearchResults(state, search, ruleInId, onRuleInFinished, onEntryClick)
                }
                else -> {
                    LedgerHead(state.accounts)
                    DoubleRule()
                    if (!state.hasEntries && state.due.isEmpty()) {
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
                            recurringActions = recurringActions,
                            writtenInId = writtenInId,
                            onWrittenInFinished = onWrittenInFinished,
                        )
                    }
                }
            }
        }
        }
    }
    if (showsRepeating) {
        if (state.repeating.isNotEmpty()) {
            RepeatingSheet(
                rows = state.repeating,
                currentYear = state.currentYear,
                onStop = recurringActions.onStop,
                onDismiss = { showsRepeating = false },
            )
        } else if (!state.isLoading) {
            // The last one was stopped: the slip closes, and stays closed when another is made.
            LaunchedEffect(Unit) { showsRepeating = false }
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
                        .then(if (index > 0) Modifier.columnStartRule(rule) else Modifier),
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

/**
 * The entries found, with their own scroll position: the ledger behind keeps its place. Each
 * new search starts from the top.
 */
@Composable
private fun SearchResults(
    state: LedgerUiState,
    search: LedgerSearch,
    ruleInId: Long?,
    onRuleInFinished: () -> Unit,
    onEntryClick: (Long) -> Unit,
) {
    if (!state.hasEntries) {
        EmptyPage(
            title = stringResource(R.string.search_empty_title),
            body = stringResource(R.string.search_empty_body),
        )
        return
    }
    val listState = rememberLazyListState()
    var shownFor by remember { mutableStateOf(search.form) }
    LaunchedEffect(search.form) {
        if (shownFor != search.form) listState.scrollToItem(0)
        shownFor = search.form
    }
    LedgerEntries(state, ruleInId, onRuleInFinished, onEntryClick, listState)
}

@Composable
private fun LedgerEntries(
    state: LedgerUiState,
    ruleInId: Long?,
    onRuleInFinished: () -> Unit,
    onEntryClick: (Long) -> Unit,
    listState: LazyListState,
    recurringActions: RecurringActions = RecurringActions(),
    writtenInId: Long? = null,
    onWrittenInFinished: () -> Unit = {},
) {
    val keys = remember(state.days, state.due) {
        buildList {
            if (state.due.isNotEmpty()) add(DUE_HEAD_KEY)
            state.due.forEach { add(dueKey(it.id)) }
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
    // The list holds on to its first visible line, so an entry that comes due while the ledger is
    // at the top would land out of sight above it.
    val dueIds = remember(state.due) { state.due.mapTo(HashSet()) { it.id } }
    val shownDueIds = remember { mutableSetOf<Long>().apply { addAll(dueIds) } }
    SideEffect {
        val isNewlyDue = dueIds.any { it !in shownDueIds }
        if (isNewlyDue && listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(0)
        shownDueIds.clear()
        shownDueIds.addAll(dueIds)
    }
    val dueActions = rememberSingleTaps(recurringActions)
    val reduceMotion = Ledger.reduceMotion
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val moneyWidth = minOf((maxWidth - PageMargin * 2) * MONEY_COLUMN_PHONE_SHARE, MONEY_COLUMN_MAX * fontScale)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        if (state.due.isNotEmpty()) {
            item(key = DUE_HEAD_KEY, contentType = "day") {
                val label = stringResource(R.string.repeat_section_due)
                LedgerSectionHead(label, spoken = label, moneyWidth = moneyWidth)
            }
            items(state.due, key = { dueKey(it.id) }, contentType = { "due" }) { row ->
                DueLine(
                    row = row,
                    currentYear = state.currentYear,
                    moneyWidth = moneyWidth,
                    actions = dueActions,
                    modifier = Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = if (reduceMotion) null else tween(220),
                    ),
                )
            }
        }
        state.days.forEach { day ->
            item(key = dayKey(day.epochDay), contentType = "day") {
                DayHead(day, state.currentYear, moneyWidth)
            }
            items(day.entries, key = { it.id }, contentType = { "entry" }) { row ->
                EntryLine(
                    row = row,
                    moneyWidth = moneyWidth,
                    ruleIn = row.id == ruleInId || row.id == writtenInId,
                    onRuleInFinished = {
                        if (row.id == ruleInId) onRuleInFinished()
                        if (row.id == writtenInId) onWrittenInFinished()
                    },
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

private const val DUE_HEAD_KEY = "due"

private fun dueKey(ruleId: Long) = "due-$ruleId"

private fun dayKey(epochDay: Long) = "day-$epochDay"

// endregion
