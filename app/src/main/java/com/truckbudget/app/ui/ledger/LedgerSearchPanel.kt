package com.truckbudget.app.ui.ledger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.FieldNote
import com.truckbudget.app.ui.common.Gap
import com.truckbudget.app.ui.common.LedgerSlipSheet
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RangePickerDialog
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.RuledTextField
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.rememberSlipState
import com.truckbudget.app.ui.spending.SpendingFormat

/** What the ledger search can ask of its owner. */
@Immutable
data class LedgerSearchActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit = {},
)

/**
 * The head of the ledger while searching, in place of the balances: the words on a ruled line,
 * the filter tab, and how many entries were found. The double rule closes it as usual.
 */
@Composable
internal fun LedgerSearchPanel(search: LedgerSearch, onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit) {
    var filtering by rememberSaveable { mutableStateOf(false) }
    val form = search.form
    // The fields keep what is typed themselves: the page state arrives a moment later, and an older
    // value put back into a field would lose letters. Clear is the only change from outside.
    var words by rememberSaveable { mutableStateOf(form.query) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Only when the search is opened: coming back to it, or turning the phone, keeps the keyboard away.
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focused && form.isBlank) focus.requestFocus()
        focused = true
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin)) {
        RuledTextField(
            value = words,
            onValueChange = { text ->
                words = text
                onChange { it.copy(query = text) }
            },
            label = stringResource(R.string.search_words),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RuledTab(
                selected = form.filterCount > 0,
                onClick = { filtering = true },
                label = if (form.filterCount > 0) {
                    stringResource(R.string.search_filters_count, form.filterCount)
                } else {
                    stringResource(R.string.search_filters)
                },
            )
            if (!form.isBlank) {
                TextButton(
                    onClick = {
                        words = ""
                        onChange { LedgerSearchForm() }
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.search_clear), maxLines = 1) }
            }
            Text(
                text = pluralStringResource(R.plurals.spending_entries, search.resultCount, search.resultCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    if (filtering) LedgerFilterSheet(search, onChange, onDismiss = { filtering = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerFilterSheet(
    search: LedgerSearch,
    onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit,
    onDismiss: () -> Unit,
) {
    LedgerSlipSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberSlipState(),
        footer = { LedgerFilterSlipShow(search.resultCount, onDismiss) },
    ) {
        LedgerFilterSlip(search, onChange)
    }
}

/** The filter slip's body. Every choice applies at once; the ledger behind it follows. */
@Composable
internal fun ColumnScope.LedgerFilterSlip(
    search: LedgerSearch,
    onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit,
) {
    val form = search.form
    Text(
        text = stringResource(R.string.search_filters),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp).semantics { heading() },
    )
    DoubleRule()
    Gap(16.dp)

    FilterGroup(stringResource(R.string.search_type)) {
        listOf(
            TransactionType.EXPENSE to R.string.mode_expense,
            TransactionType.INCOME to R.string.mode_income,
            TransactionType.TRANSFER to R.string.mode_transfer,
        ).forEach { (type, label) ->
            RuledTab(
                selected = type in form.types,
                onClick = { onChange { it.copy(types = it.types.toggle(type)) } },
                label = stringResource(label),
            )
        }
    }
    FilterGroup(stringResource(R.string.slip_date)) { DateFilter(form.dates, onChange) }
    AmountFilter(search, onChange)
    if (search.accounts.size > 1 || form.accountIds.isNotEmpty()) {
        FilterGroup(stringResource(R.string.search_account)) {
            search.accounts.forEach { account ->
                RuledTab(
                    selected = account.id in form.accountIds,
                    onClick = { onChange { it.copy(accountIds = it.accountIds.toggle(account.id)) } },
                    label = "${account.name} · ${account.currencyCode}",
                )
            }
        }
    }
    if (search.categories.isNotEmpty()) {
        FilterGroup(stringResource(R.string.slip_category)) {
            search.categories.forEach { category ->
                RuledTab(
                    selected = category.id in form.categoryIds,
                    onClick = { onChange { it.copy(categoryIds = it.categoryIds.toggle(category.id)) } },
                    label = category.name,
                    icon = CategoryIcons.forKey(category.iconKey),
                )
            }
        }
    }
}

/** The filter slip's primary action: how many entries wait behind it. */
@Composable
internal fun LedgerFilterSlipShow(resultCount: Int, onShow: () -> Unit) {
    Button(
        onClick = onShow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(pluralStringResource(R.plurals.search_show, resultCount, resultCount)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(label: String, content: @Composable () -> Unit) {
    ColumnHead(text = label, modifier = Modifier.padding(bottom = 6.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) { content() }
    Gap(16.dp)
}

@Composable
private fun DateFilter(
    dates: DatePeriod.Custom?,
    onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val locale = currentLocale()
    OutlinedButton(
        onClick = { picking = true },
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = dates?.let { SpendingFormat.periodLabel(it, locale) } ?: stringResource(R.string.search_any_date),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
    if (dates != null) {
        TextButton(
            onClick = { onChange { it.copy(startEpochDay = null, endEpochDay = null) } },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.search_any_date)) }
    }
    if (picking) {
        RangePickerDialog(
            initialStartEpochDay = dates?.startEpochDay,
            initialEndEpochDay = dates?.endEpochDay,
            onConfirm = { start, end ->
                picking = false
                onChange { it.copy(startEpochDay = start.toEpochDay(), endEpochDay = end.toEpochDay()) }
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun AmountFilter(
    search: LedgerSearch,
    onChange: ((LedgerSearchForm) -> LedgerSearchForm) -> Unit,
) {
    val form = search.form
    ColumnHead(text = stringResource(R.string.slip_amount))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PageMargin)) {
        AmountBound(
            initial = form.minInput,
            label = stringResource(R.string.search_amount_from),
            isInvalid = form.isMinInvalid,
            onValueChange = { text -> onChange { it.copy(minInput = text) } },
            modifier = Modifier.weight(1f),
        )
        AmountBound(
            initial = form.maxInput,
            label = stringResource(R.string.search_amount_to),
            isInvalid = form.isMaxInvalid,
            onValueChange = { text -> onChange { it.copy(maxInput = text) } },
            modifier = Modifier.weight(1f),
        )
    }
    if (search.accounts.distinctBy { it.currencyCode }.size > 1) {
        FieldNote(stringResource(R.string.search_amount_help), isError = false)
    }
    Gap(16.dp)
}

@Composable
private fun AmountBound(
    initial: String,
    label: String,
    isInvalid: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    Column(modifier) {
        RuledTextField(
            value = text,
            onValueChange = {
                text = it
                onValueChange(it)
            },
            label = label,
            isError = isInvalid,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        )
        FieldNote(if (isInvalid) stringResource(R.string.search_amount_invalid) else null, isError = true)
    }
}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item
