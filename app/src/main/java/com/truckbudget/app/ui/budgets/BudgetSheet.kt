package com.truckbudget.app.ui.budgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.CategoryIcons
import com.truckbudget.app.ui.common.ColumnHead
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.FieldNote
import com.truckbudget.app.ui.common.Gap
import com.truckbudget.app.ui.common.LedgerSlipSheet
import com.truckbudget.app.ui.common.RuledTab
import com.truckbudget.app.ui.common.RuledTextField
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.moneyParseMessage
import com.truckbudget.app.ui.common.rememberSlipState
import com.truckbudget.app.ui.theme.Ledger

/** What the budget slip can ask of its owner. */
@Immutable
data class BudgetSlipActions(
    val onCategoryChange: (Long) -> Unit = {},
    val onLimitChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** The budget slip in a ledger slip sheet, like the entry slip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetSheet(editor: BudgetEditorState, actions: BudgetSlipActions) {
    LedgerSlipSheet(
        onDismissRequest = actions.onDismiss,
        sheetState = rememberSlipState(),
        footer = { BudgetSlipSave(editor, actions.onSave) },
    ) {
        BudgetSlip(editor, actions)
    }
}

/** The slip's body: title and double rule, the period, the category, the limit, delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.BudgetSlip(
    editor: BudgetEditorState,
    actions: BudgetSlipActions,
    autoFocusLimit: Boolean = true,
) {
    val locale = currentLocale()
    val month = remember(editor.month, locale) { monthLabel(editor.month, locale) }
    Text(
        text = stringResource(if (editor.isNew) R.string.budget_editor_new else R.string.budget_editor_edit),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp).semantics { heading() },
    )
    DoubleRule()
    Gap(12.dp)
    Text(
        text = stringResource(R.string.budget_editor_period, month, editor.currencyCode),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Gap(16.dp)

    SlipLabel(stringResource(R.string.budget_category))
    if (editor.isNew) {
        if (editor.categories.isEmpty()) {
            Text(
                text = stringResource(R.string.budget_no_categories),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                editor.categories.forEach { category ->
                    RuledTab(
                        selected = category.id == editor.categoryId,
                        onClick = { actions.onCategoryChange(category.id) },
                        label = category.name,
                        icon = CategoryIcons.forKey(category.iconKey),
                    )
                }
            }
        }
        if (editor.categoryMissing) {
            FieldNote(text = stringResource(R.string.budget_category_missing), isError = true)
        }
    } else {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = CategoryIcons.forKey(editor.categoryIconKey),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(editor.categoryName.orEmpty(), style = MaterialTheme.typography.bodyLarge)
        }
    }
    Gap(16.dp)

    SlipLabel(stringResource(R.string.budget_limit, editor.currencyCode))
    val focus = remember { FocusRequester() }
    val limitMessage = when (val error = editor.limitError) {
        null -> null
        is LimitError.Unreadable -> moneyParseMessage(error.error, editor.currencyCode)
        LimitError.NotPositive -> stringResource(R.string.budget_limit_not_positive)
    }
    RuledTextField(
        value = editor.limitInput,
        onValueChange = actions.onLimitChange,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        textStyle = Ledger.type.slipAmount.copy(textAlign = TextAlign.End),
        isError = limitMessage != null,
        suffix = { Text(editor.currencyCode, style = Ledger.type.currency, modifier = Modifier.padding(start = 6.dp)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onSave() }),
    )
    FieldNote(text = limitMessage ?: stringResource(R.string.budget_limit_help), isError = limitMessage != null)
    if (autoFocusLimit && editor.isNew) {
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    val failure = when (editor.failure) {
        null -> null
        BudgetFailure.REJECTED -> stringResource(R.string.budget_rejected)
        BudgetFailure.UNEXPECTED -> stringResource(R.string.budget_unexpected)
        BudgetFailure.DELETE_FAILED -> stringResource(R.string.budget_delete_failed)
    }
    FieldNote(text = failure, isError = true)

    if (!editor.isNew) {
        Gap(16.dp)
        TextButton(
            onClick = actions.onDelete,
            enabled = !editor.isSaving,
            shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.budget_delete)) }
    }
}

/** The slip's primary action, pinned to its bottom edge above the keyboard. */
@Composable
fun BudgetSlipSave(editor: BudgetEditorState, onSave: () -> Unit) {
    Button(
        onClick = onSave,
        enabled = !editor.isSaving && (!editor.isNew || editor.categories.isNotEmpty()),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Text(stringResource(if (editor.isNew) R.string.budget_save_new else R.string.budget_save_edit))
    }
}

@Composable
private fun SlipLabel(text: String) {
    ColumnHead(text = text, modifier = Modifier.padding(bottom = 6.dp), maxLines = 2)
}
