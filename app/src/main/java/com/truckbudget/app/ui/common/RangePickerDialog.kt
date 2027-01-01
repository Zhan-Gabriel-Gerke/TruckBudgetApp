package com.truckbudget.app.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.truckbudget.app.R
import com.truckbudget.app.ui.theme.Ledger
import java.time.LocalDate

private const val MILLIS_PER_DAY = 86_400_000L

/**
 * A dialog that picks a range of dates, both ends included; one tap picks a single day. The
 * picker works in UTC midnights; they are turned into local dates by their epoch day, as the
 * entry slip's date picker does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangePickerDialog(
    initialStartEpochDay: Long?,
    initialEndEpochDay: Long?,
    onConfirm: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartEpochDay?.times(MILLIS_PER_DAY),
        initialSelectedEndDateMillis = initialEndEpochDay?.times(MILLIS_PER_DAY),
    )
    val start = state.selectedStartDateMillis
    val end = state.selectedEndDateMillis ?: start
    // Material marks the days between the ends with the tab colour, which the paper swallows.
    val colors = DatePickerDefaults.colors(
        containerColor = Ledger.colors.slip,
        dayInSelectionRangeContainerColor = lerp(Ledger.colors.slip, Ledger.colors.ruleStrong, 0.35f),
        dayInSelectionRangeContentColor = MaterialTheme.colorScheme.onSurface,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = start != null,
                onClick = {
                    if (start != null && end != null) {
                        onConfirm(
                            LocalDate.ofEpochDay(Math.floorDiv(start, MILLIS_PER_DAY)),
                            LocalDate.ofEpochDay(Math.floorDiv(end, MILLIS_PER_DAY)),
                        )
                    }
                },
            ) { Text(stringResource(R.string.spending_range_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        shape = MaterialTheme.shapes.large,
        colors = colors,
    ) {
        DateRangePicker(
            state = state,
            colors = colors,
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    stringResource(R.string.spending_range_title),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                )
            },
        )
    }
}
