package com.truckbudget.app.ui.transaction

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.FieldNote
import com.truckbudget.app.ui.common.Gap
import com.truckbudget.app.ui.common.RuledTextField
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.LedgerSlipSheet
import com.truckbudget.app.ui.common.rememberSlipState
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.RuledTabRow
import com.truckbudget.app.ui.common.labelRes
import com.truckbudget.app.ui.common.messageRes
import com.truckbudget.app.ui.common.moneyParseMessage
import com.truckbudget.app.ui.ledger.dayLabel
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** What the slip can ask of its owner. */
@Immutable
data class SlipActions(
    val onModeChange: (EntryMode) -> Unit = {},
    val onAmountChange: (String) -> Unit = {},
    val onTargetAmountChange: (String) -> Unit = {},
    val onAccountChange: (Long) -> Unit = {},
    val onTargetAccountChange: (Long) -> Unit = {},
    val onCategoryChange: (Long) -> Unit = {},
    val onDateChange: (Long) -> Unit = {},
    val onNoteChange: (String) -> Unit = {},
    val onRepeatChange: (RepeatFrequency?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
)

private const val MILLIS_PER_DAY = 86_400_000L

/** The add/edit slip in a Material modal bottom sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionSheet(
    state: TransactionSheetUiState,
    actions: SlipActions,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberSlipState()
    LedgerSlipSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        footer = { TransactionSlipSave(state = state, onSave = actions.onSave) },
    ) {
        TransactionSlip(state = state, actions = actions)
    }
}

/** The slip's body: written top to bottom in the order a person thinks of an entry. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.TransactionSlip(
    state: TransactionSheetUiState,
    actions: SlipActions,
    autoFocusAmount: Boolean = true,
) {
    val fieldError = state.validationError
    fun errorFor(field: SlipField) = fieldError?.takeIf { it.field == field }

    Text(
        text = stringResource(
            when {
                state.isEditing -> R.string.slip_title_edit
                state.isDue -> R.string.slip_title_due
                else -> R.string.slip_title_new
            },
        ),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp).semantics { heading() },
    )
    DoubleRule()
    Gap(16.dp)

    if (state.isLoading) return

    if (state.isDue) {
        FieldNote(stringResource(R.string.slip_due_help), isError = false, Modifier.padding(bottom = 16.dp))
    }
    ModeSelector(state.mode, actions.onModeChange)
    Gap(20.dp)

    // Amount, in the source account's currency.
    val amountFocus = remember { FocusRequester() }
    val amountMessage = state.amountError?.let { moneyParseMessage(it, state.sourceCurrency) }
        ?: errorFor(SlipField.AMOUNT)?.let { stringResource(it.messageRes) }
    // A transfer's first amount is what was sent; it pairs with "Amount received".
    val amountLabelRes = if (state.mode == EntryMode.TRANSFER) R.string.slip_amount_sent else R.string.slip_amount_in
    SlipLabel(
        state.sourceCurrency?.let { stringResource(amountLabelRes, it) }
            ?: stringResource(R.string.slip_amount),
    )
    AmountField(
        value = state.amountInput,
        onValueChange = actions.onAmountChange,
        currencyCode = state.sourceCurrency,
        error = amountMessage,
        textStyle = Ledger.type.slipAmount,
        modifier = Modifier.focusRequester(amountFocus),
    )
    if (autoFocusAmount && !state.isEditing && !state.isDue) {
        LaunchedEffect(Unit) { amountFocus.requestFocus() }
    }
    Gap(16.dp)

    // Account.
    SlipLabel(
        stringResource(
            when (state.mode) {
                EntryMode.EXPENSE -> R.string.slip_account_expense
                EntryMode.INCOME -> R.string.slip_account_income
                EntryMode.TRANSFER -> R.string.slip_account_transfer
            },
        ),
    )
    RuledTabRow {
        state.accounts.forEach { account ->
            RuledTab(
                selected = account.id == state.accountId,
                onClick = { actions.onAccountChange(account.id) },
                label = "${account.name} · ${account.currencyCode}",
            )
        }
    }
    FieldMessage(errorFor(SlipField.ACCOUNT)?.let { stringResource(it.messageRes) })
    Gap(12.dp)

    if (state.mode == EntryMode.TRANSFER) {
        SlipLabel(stringResource(R.string.slip_target))
        if (state.targetAccounts.isEmpty()) {
            Text(
                text = stringResource(R.string.slip_no_target),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            RuledTabRow {
                state.targetAccounts.forEach { account ->
                    RuledTab(
                        selected = account.id == state.targetAccountId,
                        onClick = { actions.onTargetAccountChange(account.id) },
                        label = "${account.name} · ${account.currencyCode}",
                    )
                }
            }
        }
        FieldMessage(errorFor(SlipField.TARGET_ACCOUNT)?.let { stringResource(it.messageRes) })
        val targetCurrency = state.targetCurrency
        val sourceCurrency = state.sourceCurrency
        if (state.needsTargetAmount && targetCurrency != null && sourceCurrency != null) {
            Gap(12.dp)
            SlipLabel(stringResource(R.string.slip_amount_received, targetCurrency))
            AmountField(
                value = state.targetAmountInput,
                onValueChange = actions.onTargetAmountChange,
                currencyCode = targetCurrency,
                error = state.targetAmountError?.let { moneyParseMessage(it, targetCurrency) }
                    ?: errorFor(SlipField.TARGET_AMOUNT)?.let { stringResource(it.messageRes) },
                help = stringResource(R.string.slip_amount_received_help, sourceCurrency, targetCurrency),
                textStyle = MaterialTheme.typography.headlineMedium,
            )
        } else {
            FieldMessage(errorFor(SlipField.TARGET_AMOUNT)?.let { stringResource(it.messageRes) })
        }
    } else {
        SlipLabel(stringResource(R.string.slip_category))
        if (state.categories.isEmpty()) {
            Text(
                text = stringResource(R.string.slip_no_categories),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RuledTabRow {
            state.categories.forEach { category ->
                RuledTab(
                    selected = category.id == state.categoryId,
                    onClick = { actions.onCategoryChange(category.id) },
                    label = category.name,
                    icon = CategoryIcons.forKey(category.iconKey),
                )
            }
        }
        FieldMessage(errorFor(SlipField.CATEGORY)?.let { stringResource(it.messageRes) })
    }
    Gap(12.dp)

    SlipLabel(stringResource(R.string.slip_date))
    DateField(state.dateEpochDay, actions.onDateChange)
    Gap(12.dp)

    if (!state.isEditing && !state.isDue) {
        RepeatField(state, actions.onRepeatChange)
        Gap(12.dp)
    }

    RuledTextField(
        value = state.note,
        onValueChange = actions.onNoteChange,
        label = stringResource(R.string.slip_note),
        modifier = Modifier.fillMaxWidth(),
        singleLine = false,
        maxLines = 4,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { actions.onSave() }),
    )

    FieldMessage(
        when {
            state.unexpectedError -> stringResource(R.string.error_entry_unexpected)
            else -> errorFor(SlipField.FORM)?.let { stringResource(it.messageRes) }
        },
    )
    if (state.isEditing) {
        Gap(16.dp)
        TextButton(
            onClick = actions.onDelete,
            enabled = !state.isSaving,
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.slip_delete))
        }
    }
}

/** The slip's primary action, pinned to its bottom edge above the keyboard. */
@Composable
fun TransactionSlipSave(state: TransactionSheetUiState, onSave: () -> Unit) {
    if (state.isLoading) return
    Button(
        onClick = onSave,
        enabled = !state.isSaving,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(
            stringResource(
                when {
                    state.isEditing -> R.string.slip_save_edit
                    state.isDue -> R.string.repeat_write_in
                    else -> R.string.slip_save_new
                },
            ),
        )
    }
}

@Composable
private fun ModeSelector(mode: EntryMode, onModeChange: (EntryMode) -> Unit) {
    val labels = mapOf(
        EntryMode.INCOME to R.string.mode_income,
        EntryMode.EXPENSE to R.string.mode_expense,
        EntryMode.TRANSFER to R.string.mode_transfer,
    )
    val order = listOf(EntryMode.EXPENSE, EntryMode.INCOME, EntryMode.TRANSFER)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        order.forEachIndexed { index, entryMode ->
            SegmentedButton(
                selected = entryMode == mode,
                onClick = { onModeChange(entryMode) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = order.size,
                    baseShape = MaterialTheme.shapes.extraSmall,
                ),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    activeBorderColor = Ledger.colors.ruleStrong,
                    inactiveContainerColor = Color.Transparent,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline,
                ),
                label = { Text(stringResource(labels.getValue(entryMode)), maxLines = 1) },
            )
        }
    }
}

/** Once, or every week or month from the entry's date on, with the next date written out. */
@Composable
private fun RepeatField(state: TransactionSheetUiState, onRepeatChange: (RepeatFrequency?) -> Unit) {
    SlipLabel(stringResource(R.string.slip_repeat))
    RuledTabRow {
        (listOf(null) + RepeatFrequency.entries).forEach { frequency ->
            RuledTab(
                selected = state.repeat == frequency,
                onClick = { onRepeatChange(frequency) },
                label = stringResource(frequency?.labelRes ?: R.string.repeat_once),
            )
        }
    }
    val nextDue = state.nextDueEpochDay ?: return
    val locale = currentLocale()
    val year = LocalDate.ofEpochDay(state.dateEpochDay).year
    FieldNote(stringResource(R.string.slip_repeat_help, dayLabel(nextDue, year, locale)), isError = false)
}

@Composable
private fun SlipLabel(text: String) {
    ColumnHead(text = text, modifier = Modifier.padding(bottom = 6.dp), maxLines = 2)
}

@Composable
private fun FieldMessage(message: String?) = FieldNote(text = message, isError = true)

@Composable
private fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    currencyCode: String?,
    error: String?,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    help: String? = null,
) {
    RuledTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        textStyle = textStyle.copy(textAlign = TextAlign.End),
        errorMessage = error,
        suffix = currencyCode?.let { code ->
            { Text(code, style = Ledger.type.currency, modifier = Modifier.padding(start = 6.dp)) }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    )
    FieldNote(text = error ?: help, isError = error != null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(epochDay: Long, onDateChange: (Long) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    // The same locale source as the ledger's day heads: the configuration, so it follows changes.
    val locale = currentLocale()
    val label = remember(epochDay, locale) {
        LocalDate.ofEpochDay(epochDay).format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale),
        )
    }
    val description = stringResource(R.string.slip_change_date, label)
    OutlinedButton(
        onClick = { picking = true },
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(label, modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (picking) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = epochDay * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onDateChange(Math.floorDiv(it, MILLIS_PER_DAY)) }
                        picking = false
                    },
                ) { Text(stringResource(R.string.date_pick_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            shape = MaterialTheme.shapes.large,
        ) {
            DatePicker(state = pickerState)
        }
    }
}
