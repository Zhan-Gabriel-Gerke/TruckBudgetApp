package com.truckbudget.app.ui.ledger

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.ui.common.DoubleRule
import com.truckbudget.app.ui.common.HairlineRule
import com.truckbudget.app.ui.common.LedgerSlipSheet
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.PageMargin
import com.truckbudget.app.ui.common.currentLocale
import com.truckbudget.app.ui.common.labelRes
import com.truckbudget.app.ui.common.rememberSlipState
import com.truckbudget.app.ui.theme.Ledger

/** What can be done with repeating entries. Dates are passed back so that one tap acts once. */
@Immutable
data class RecurringActions(
    val onWriteIn: (ruleId: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    /** Opens the due entry to be changed before it is written in. */
    val onChange: (ruleId: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    val onSkip: (ruleId: Long, dueEpochDay: Long) -> Unit = { _, _ -> },
    val onStop: (ruleId: Long) -> Unit = {},
)

/** Two taps closer than this are one double tap. */
private const val DOUBLE_TAP_MILLIS = 500L

/**
 * [actions] with the second half of a double tap left out. After the first tap the next date, or
 * the next entry, slides under the finger, and it must not be written in or skipped by accident.
 */
@Composable
internal fun rememberSingleTaps(actions: RecurringActions): RecurringActions = remember(actions) {
    var lastTap = Long.MIN_VALUE / 2
    fun once(action: () -> Unit) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTap >= DOUBLE_TAP_MILLIS) action()
        lastTap = now
    }
    actions.copy(
        onWriteIn = { id, day -> once { actions.onWriteIn(id, day) } },
        onChange = { id, day -> once { actions.onChange(id, day) } },
        onSkip = { id, day -> once { actions.onSkip(id, day) } },
    )
}

/**
 * A repeating entry waiting at the top of the ledger, in the ledger's own columns. Tapping the
 * entry opens it to be changed first. "Write in" writes it as it is, except for a transfer
 * between currencies: what arrives is different every time, so that one always opens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DueLine(
    row: RecurringRow,
    currentYear: Int,
    moneyWidth: Dp,
    actions: RecurringActions,
    modifier: Modifier = Modifier,
) {
    val rule = Ledger.colors.rule
    val name = row.entry.spokenName()
    Column(
        modifier
            .fillMaxWidth()
            .moneyColumnRule(rule, moneyWidth, LocalLayoutDirection.current)
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            .padding(bottom = 6.dp),
    ) {
        RecurringText(
            row = row,
            schedule = row.schedule(R.string.repeat_due, currentYear),
            moneyWidth = moneyWidth,
            modifier = Modifier
                .clickable(onClickLabel = stringResource(R.string.a11y_repeat_change)) {
                    actions.onChange(row.id, row.nextEpochDay)
                }
                .padding(horizontal = PageMargin)
                .padding(top = 10.dp, bottom = 4.dp),
        )
        // In the entry's column; a large font wraps Skip under Write in, clear of the rule.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(start = PageMargin, top = 4.dp, end = moneyWidth + PageMargin * 2),
        ) {
            val writeIn = stringResource(R.string.a11y_repeat_write_in, name)
            val skip = stringResource(R.string.a11y_repeat_skip, name)
            OutlinedButton(
                onClick = {
                    val write = if (row.entry.isCrossCurrencyTransfer) actions.onChange else actions.onWriteIn
                    write(row.id, row.nextEpochDay)
                },
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = writeIn },
            ) { Text(stringResource(R.string.repeat_write_in), maxLines = 1) }
            TextButton(
                onClick = { actions.onSkip(row.id, row.nextEpochDay) },
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = skip },
            ) { Text(stringResource(R.string.repeat_skip), maxLines = 1) }
        }
    }
}

/** The slip that lists every repeating entry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepeatingSheet(
    rows: List<RecurringRow>,
    currentYear: Int,
    onStop: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    LedgerSlipSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberSlipState(),
        footer = { RepeatingSlipDone(onDismiss) },
    ) { RepeatingSlip(rows, currentYear, onStop) }
}

@Composable
internal fun ColumnScope.RepeatingSlip(rows: List<RecurringRow>, currentYear: Int, onStop: (Long) -> Unit) {
    var stoppingId by rememberSaveable { mutableStateOf<Long?>(null) }
    Text(
        text = stringResource(R.string.repeat_title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp).semantics { heading() },
    )
    DoubleRule()
    Text(
        text = stringResource(R.string.repeat_change_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp),
    )
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The slip already has the page's margins.
        val moneyWidth = moneyColumnWidth(maxWidth + PageMargin * 2, fontScale)
        Column {
            rows.forEachIndexed { index, row ->
                if (index > 0) HairlineRule()
                val stop = stringResource(R.string.a11y_repeat_stop, row.entry.spokenName())
                RecurringText(
                    row = row,
                    schedule = row.schedule(R.string.repeat_next, currentYear),
                    moneyWidth = moneyWidth,
                    modifier = Modifier.padding(top = 12.dp),
                )
                TextButton(
                    onClick = { stoppingId = row.id },
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
                    // In line with the entry's text above it.
                    contentPadding = PaddingValues(end = 12.dp),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = stop },
                ) { Text(stringResource(R.string.repeat_stop)) }
            }
        }
    }
    rows.firstOrNull { it.id == stoppingId }?.let { row ->
        StopRepeatingDialog(
            row = row,
            onConfirm = {
                stoppingId = null
                onStop(row.id)
            },
            onDismiss = { stoppingId = null },
        )
    }
}

/** Stopping cannot be undone, so it is asked for by name, amount and frequency. */
@Composable
private fun StopRepeatingDialog(row: RecurringRow, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = Ledger.colors.slip,
        title = {
            Text(stringResource(R.string.repeat_stop_title, row.entry.note?.takeIf { it.isNotBlank() } ?: row.entry.title()))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.repeat_stop_entry,
                        row.entry.title(),
                        MoneyFormat.unsigned(row.entry.amountMinor, row.entry.currencyCode),
                        row.entry.currencyCode,
                        stringResource(row.frequency.labelRes),
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(stringResource(R.string.repeat_stop_body))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = Ledger.colors.moneyOut),
            ) { Text(stringResource(R.string.repeat_stop_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
internal fun RepeatingSlipDone(onDone: () -> Unit) {
    Button(
        onClick = onDone,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.action_done)) }
}

/** The entry as the ledger writes it, with its [schedule] on the last line. */
@Composable
private fun RecurringText(row: RecurringRow, schedule: String, moneyWidth: Dp, modifier: Modifier = Modifier) {
    val waiting = row.datesWaiting.takeIf { it > 1 }?.let { pluralStringResource(R.plurals.repeat_dates_waiting, it, it) }
    val spoken = listOfNotNull(schedule, waiting, entryDescription(row.entry)).joinToString()
    Row(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(end = PageMargin)) {
            EntryText(row.entry)
            Text(
                text = schedule,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (waiting != null) {
                Text(
                    text = waiting,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Column(Modifier.width(moneyWidth), horizontalAlignment = Alignment.End) { EntryAmount(row.entry) }
    }
}

@Composable
private fun EntryRow.title(): String = if (type == TransactionType.TRANSFER) {
    stringResource(R.string.entry_transfer_title, targetAccountName.orEmpty())
} else {
    categoryName.orEmpty()
}

/** What tells this entry from others in its category: "Utility bills, Electricity, 64.20 euros". */
@Composable
private fun EntryRow.spokenName(): String = listOfNotNull(
    title(),
    note?.takeIf { it.isNotBlank() },
    MoneyFormat.spokenSigned(LocalResources.current, amountMinor, currencyCode),
).joinToString()

/** "Due Sat 12 Dec · Every month" or "Every month · next Tue 12 Jan 2027". */
@Composable
private fun RecurringRow.schedule(@StringRes format: Int, currentYear: Int): String = stringResource(
    format,
    dayLabel(nextEpochDay, currentYear, currentLocale()),
    stringResource(frequency.labelRes),
)
