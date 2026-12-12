package com.truckbudget.app.ui.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.EmptyPage
import com.truckbudget.app.ui.common.FieldNote
import com.truckbudget.app.ui.common.FitWidth
import com.truckbudget.app.ui.common.Gap
import com.truckbudget.app.ui.common.HairlineRule
import com.truckbudget.app.ui.common.InkStampFab
import com.truckbudget.app.ui.common.LedgerSlipSheet
import com.truckbudget.app.ui.common.rememberSlipState
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.RollingFigures
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.RuledTextField
import com.truckbudget.app.ui.common.labelRes
import com.truckbudget.app.ui.common.moneyParseMessage
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.theme.Ledger

/** What the accounts page can ask of its owner. */
data class AccountsActions(
    val onAdd: () -> Unit = {},
    val onEdit: (Long) -> Unit = {},
    val onToggleArchived: () -> Unit = {},
    val onRestore: (Long) -> Unit = {},
)

/** The accounts page, stateless. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    state: AccountsUiState,
    actions: AccountsActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.accounts_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            InkStampFab(
                onClick = actions.onAdd,
                contentDescription = stringResource(R.string.accounts_add),
                icon = Icons.Filled.Add,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (state.isLoading) return@Scaffold
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            if (state.active.isEmpty()) {
                item {
                    EmptyPage(
                        title = stringResource(R.string.accounts_empty_title),
                        body = stringResource(R.string.accounts_empty_body),
                        actionLabel = stringResource(R.string.accounts_add),
                        onAction = actions.onAdd,
                    )
                }
            } else {
                item { ColumnHeads() }
                items(state.active, key = { it.id }) { row ->
                    ActiveAccountLine(row, onClick = { actions.onEdit(row.id) })
                }
            }
            if (state.archived.isNotEmpty()) {
                item { ArchivedToggle(state.archived.size, state.showArchived, actions.onToggleArchived) }
                if (state.showArchived) {
                    items(state.archived, key = { "archived-${it.id}" }) { row ->
                        ArchivedAccountLine(row, onRestore = { actions.onRestore(row.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnHeads() {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(top = 4.dp, bottom = 8.dp)) {
            ColumnHead(stringResource(R.string.accounts_column_account), Modifier.weight(1f))
            ColumnHead(stringResource(R.string.accounts_column_balance))
        }
        DoubleRule()
    }
}

@Composable
private fun ActiveAccountLine(row: ActiveAccountRow, onClick: () -> Unit) {
    val resources = LocalResources.current
    val typeLabel = stringResource(row.type.labelRes)
    val spoken = stringResource(
        R.string.a11y_head_account,
        "${row.name}, $typeLabel",
        MoneyFormat.spokenSigned(resources, row.balanceMinor, row.currencyCode),
    )
    val rule = Ledger.colors.rule
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken }
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(horizontal = PageMargin, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(0.55f).padding(end = 12.dp)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ColumnHead(
                text = stringResource(R.string.accounts_type_and_currency, typeLabel, row.currencyCode),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(Modifier.weight(0.45f), horizontalAlignment = Alignment.End) {
            FitWidth(Modifier.fillMaxWidth()) {
                RollingFigures(
                    text = MoneyFormat.signed(row.balanceMinor, row.currencyCode),
                    style = Ledger.type.balance,
                    color = if (row.balanceMinor < 0) Ledger.colors.moneyOut else Ledger.colors.moneyIn,
                )
            }
            Text(row.currencyCode, style = Ledger.type.currency, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ArchivedToggle(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
            .heightIn(min = 48.dp)
            .clickable(onClick = onToggle)
            .padding(horizontal = PageMargin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = pluralStringResource(R.plurals.accounts_archived_toggle, count, count),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HairlineRule()
}

@Composable
private fun ArchivedAccountLine(row: ArchivedAccountRow, onRestore: () -> Unit) {
    val rule = Ledger.colors.rule
    val restoreLabel = stringResource(R.string.accounts_restore_named, row.name)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(start = PageMargin, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ColumnHead(
                text = stringResource(R.string.accounts_type_and_currency, stringResource(row.type.labelRes), row.currencyCode),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onRestore,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = restoreLabel },
            shape = MaterialTheme.shapes.small,
        ) { Text(stringResource(R.string.accounts_restore)) }
    }
}

// region editor

/** The account form in a ledger slip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountEditorSheet(
    editor: AccountEditorState,
    actions: AccountEditorActions,
) {
    val sheetState = rememberSlipState()
    LedgerSlipSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = sheetState,
        footer = {
            Button(
                onClick = actions.onSave,
                enabled = !editor.isSaving,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(if (editor.isNew) R.string.account_save_new else R.string.account_save_edit)) }
        },
    ) {
        AccountEditorSlip(editor, actions)
    }
}

data class AccountEditorActions(
    val onNameChange: (String) -> Unit = {},
    val onTypeChange: (AccountType) -> Unit = {},
    val onCurrencyChange: (String) -> Unit = {},
    val onInitialBalanceChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onArchive: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.AccountEditorSlip(editor: AccountEditorState, actions: AccountEditorActions) {
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    Text(
        text = stringResource(if (editor.isNew) R.string.account_editor_new else R.string.account_editor_edit),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp).semantics { heading() },
    )
    DoubleRule()
    Gap(12.dp)

    val nameError = if (editor.nameError) stringResource(R.string.account_name_error) else null
    RuledTextField(
        value = editor.name,
        onValueChange = actions.onNameChange,
        label = stringResource(R.string.account_name),
        isError = nameError != null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    FieldNote(text = nameError, isError = true)
    Gap(16.dp)

    ColumnHead(stringResource(R.string.account_type), Modifier.padding(bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AccountType.entries.forEach { type ->
            RuledTab(
                selected = type == editor.type,
                onClick = { actions.onTypeChange(type) },
                label = stringResource(type.labelRes),
            )
        }
    }
    Gap(16.dp)

    ColumnHead(stringResource(R.string.account_currency), Modifier.padding(bottom = 6.dp))
    val currencyDescription = stringResource(R.string.account_currency_choose, editor.currencyCode)
    OutlinedButton(
        onClick = { pickingCurrency = true },
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = currencyDescription },
    ) {
        Text(editor.currencyCode, style = MaterialTheme.typography.titleMedium)
        Text(
            text = currencyName(editor.currencyCode),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (editor.currencyError == CurrencyError.LOCKED) {
        FieldNote(text = stringResource(R.string.account_currency_locked), isError = true)
    }
    Gap(16.dp)

    val balanceError = editor.balanceError?.let { moneyParseMessage(it, editor.currencyCode) }
    RuledTextField(
        value = editor.initialBalanceInput,
        onValueChange = actions.onInitialBalanceChange,
        label = stringResource(R.string.account_starting_balance),
        isError = balanceError != null,
        suffix = { Text(editor.currencyCode, style = Ledger.type.currency, modifier = Modifier.padding(start = 6.dp)) },
        textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
    FieldNote(
        text = balanceError ?: stringResource(R.string.account_starting_balance_help),
        isError = balanceError != null,
    )
    if (!editor.isNew) {
        Gap(16.dp)
        TextButton(
            onClick = actions.onArchive,
            enabled = !editor.isSaving,
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.account_archive)) }
    }

    if (pickingCurrency) {
        CurrencyPickerDialog(
            selected = editor.currencyCode,
            onPick = {
                actions.onCurrencyChange(it)
                pickingCurrency = false
            },
            onDismiss = { pickingCurrency = false },
        )
    }
}

/** The platform's display name for [code], or nothing if it has none. Display only. */
@Composable
private fun currencyName(code: String): String {
    val locale = currentLocale()
    return remember(code, locale) {
        runCatching { java.util.Currency.getInstance(code).getDisplayName(locale) }
            .getOrNull()
            ?.takeIf { it != code }
            .orEmpty()
    }
}

/** A searchable list of every supported currency, matched by code or name. */
@Composable
private fun CurrencyPickerDialog(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = currentLocale()
    val all = remember(locale) {
        CurrencyScale.supportedCodes.sorted().map { code ->
            code to runCatching { java.util.Currency.getInstance(code).getDisplayName(locale) }.getOrDefault(code)
        }
    }
    val matches = remember(query, all) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { (code, name) -> code.contains(q, ignoreCase = true) || name.contains(q, ignoreCase = true) }
    }
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.large,
            color = Ledger.colors.slip,
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(Modifier.padding(top = 16.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.currency_search)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                if (matches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.currency_none, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(PageMargin),
                    )
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(matches, key = { it.first }) { (code, name) ->
                        val isSelected = code == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onPick(code) }
                                .padding(horizontal = PageMargin, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = code,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isSelected) Ledger.colors.ruleStrong else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(width = 56.dp, height = 24.dp),
                            )
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Confirms archiving [name]. */
@Composable
fun ArchiveDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = Ledger.colors.slip,
        title = { Text(stringResource(R.string.archive_dialog_title, name)) },
        text = { Text(stringResource(R.string.archive_dialog_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            ) { Text(stringResource(R.string.archive_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

// endregion
