package com.truckbudget.app.ui.spending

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.ledger.DayHead
import com.truckbudget.app.ui.ledger.EntryLine
import com.truckbudget.app.ui.ledger.moneyColumnWidth
import com.truckbudget.app.ui.theme.Ledger

private val PAGE_MAX_WIDTH = 840.dp

/**
 * The entries behind one category line, stateless: the category over the period and currency,
 * a head with the total and the number of entries closed by the double rule, then the entries
 * ruled by day exactly as on the ledger. An entry opens its slip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryTransactionsScreen(
    state: CategoryTransactionsUiState,
    onBack: () -> Unit,
    onEntryClick: (Long) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val page = state.page
    val locale = currentLocale()
    val periodLabel = page?.let { SpendingFormat.periodLabel(it.period, locale) }
        ?: stringResource(R.string.spending_all_time)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                TopAppBar(
                    modifier = Modifier.widthIn(max = PAGE_MAX_WIDTH),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (page?.categoryIconKey != null) {
                                Icon(
                                    imageVector = CategoryIcons.forKey(page.categoryIconKey),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = when {
                                    page?.categoryName == null -> stringResource(R.string.spending_category_unknown)
                                    page.isCategoryArchived ->
                                        stringResource(R.string.budget_line_archived, page.categoryName)
                                    else -> page.categoryName
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                when {
                    state.isLoading -> Unit
                    page == null -> EmptyPage(
                        title = stringResource(R.string.spending_category_unknown),
                        body = stringResource(R.string.spending_drill_unreadable),
                    )
                    else -> DrillContent(page, periodLabel, onEntryClick)
                }
            }
        }
    }
}

@Composable
private fun DrillContent(page: CategoryTransactionsPage, periodLabel: String, onEntryClick: (Long) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val moneyWidth = moneyColumnWidth(maxWidth, fontScale)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            // A total that could not be read is never shown as zero.
            if (!page.isError) {
                item(key = "head", contentType = "head") {
                    DrillHead(page, periodLabel)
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
                page.days.isEmpty() -> item(key = "empty", contentType = "empty") {
                    EmptyPage(
                        title = stringResource(R.string.spending_empty_title, periodLabel),
                        body = stringResource(R.string.spending_drill_empty_body, page.currencyCode),
                    )
                }
                else -> page.days.forEach { day ->
                    item(key = "day-${day.epochDay}", contentType = "day") {
                        DayHead(day, page.currentYear, moneyWidth)
                    }
                    items(day.entries, key = { it.id }, contentType = { "entry" }) { row ->
                        EntryLine(
                            row = row,
                            moneyWidth = moneyWidth,
                            ruleIn = false,
                            onRuleInFinished = {},
                            onClick = { onEntryClick(row.id) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The period and currency as a column head over the total, and the number of entries, right
 * aligned like the ledger head.
 */
@Composable
private fun DrillHead(page: CategoryTransactionsPage, periodLabel: String) {
    val resources = LocalResources.current
    val entries = pluralStringResource(R.plurals.spending_entries, page.entryCount, page.entryCount)
    val spoken = stringResource(
        R.string.a11y_spending_drill_head,
        periodLabel,
        MoneyFormat.spokenSigned(resources, page.totalMinor, page.currencyCode),
        entries,
    )
    val rule = Ledger.colors.rule
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        Column(
            Modifier.weight(2f).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            ColumnHead(text = periodLabel, modifier = Modifier.fillMaxWidth(), maxLines = 2)
            Spacer(Modifier.height(6.dp))
            FitWidth(Modifier.fillMaxWidth()) {
                RollingFigures(
                    text = MoneyFormat.unsigned(page.totalMinor, page.currencyCode),
                    style = Ledger.type.balance,
                    color = Ledger.colors.moneyIn,
                )
            }
            Text(page.currencyCode, style = Ledger.type.currency, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(
            Modifier
                .weight(1f)
                .drawBehind { drawLine(rule, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) }
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
        ) {
            ColumnHead(text = stringResource(R.string.spending_head_entries), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            FitWidth(Modifier.fillMaxWidth()) {
                RollingFigures(text = page.entryCount.toString(), style = Ledger.type.balance, color = Ledger.colors.moneyIn)
            }
        }
    }
}
