package com.truckbudget.app.ui.ledger

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.restoreFailedRes
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.SlipOutcome
import com.truckbudget.app.ui.transaction.TransactionSheet
import com.truckbudget.app.ui.transaction.TransactionSheetViewModel
import kotlinx.coroutines.launch

/** The ledger destination: wires the ledger and the slip view models to the stateless screen. */
@Composable
fun LedgerRoute(
    onOpenFirstAccount: () -> Unit,
    modifier: Modifier = Modifier,
    ledgerViewModel: LedgerViewModel = hiltViewModel(),
    sheetViewModel: TransactionSheetViewModel = hiltViewModel(),
) {
    val state by ledgerViewModel.uiState.collectAsStateWithLifecycle()
    val sheet by sheetViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var ruleInId by rememberSaveable { mutableStateOf<Long?>(null) }

    val resources = LocalResources.current
    LaunchedEffect(sheet.outcome) {
        when (val outcome = sheet.outcome) {
            null -> Unit
            is SlipOutcome.Saved -> {
                ruleInId = outcome.transactionId
                sheetViewModel.consumeOutcome()
            }
            is SlipOutcome.Deleted -> {
                sheetViewModel.consumeOutcome()
                ledgerViewModel.onEntryDeleted(outcome.transaction)
            }
            SlipOutcome.EntryMissing -> {
                sheetViewModel.consumeOutcome()
                // Its own scope: consuming the outcome restarts this effect.
                scope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.entry_missing))
                }
            }
        }
    }

    // The undo offer is held by the view model. Leaving the tab cancels this snackbar without
    // answering it, so the offer is shown again on return; only a timeout or swipe lets it go.
    LaunchedEffect(state.pendingUndo) {
        if (state.pendingUndo == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.entry_deleted),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            ledgerViewModel.undoDelete()
        } else {
            ledgerViewModel.dismissUndo()
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        ledgerViewModel.consumeMessage()
        scope.launch {
            when (message) {
                is LedgerMessage.RestoreFailed ->
                    snackbarHostState.showSnackbar(resources.getString(message.reason.restoreFailedRes))
            }
        }
    }

    LedgerScreen(
        state = state,
        ruleInId = ruleInId,
        onRuleInFinished = { ruleInId = null },
        onAddEntry = sheetViewModel::openNew,
        onEntryClick = sheetViewModel::openEdit,
        onOpenFirstAccount = onOpenFirstAccount,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )

    if (sheet.isOpen) {
        TransactionSheet(
            state = sheet,
            actions = remember(sheetViewModel) {
                SlipActions(
                    onModeChange = sheetViewModel::onModeChange,
                    onAmountChange = sheetViewModel::onAmountChange,
                    onTargetAmountChange = sheetViewModel::onTargetAmountChange,
                    onAccountChange = sheetViewModel::onAccountChange,
                    onTargetAccountChange = sheetViewModel::onTargetAccountChange,
                    onCategoryChange = sheetViewModel::onCategoryChange,
                    onDateChange = sheetViewModel::onDateChange,
                    onNoteChange = sheetViewModel::onNoteChange,
                    onSave = sheetViewModel::save,
                    onDelete = sheetViewModel::delete,
                )
            },
            onDismiss = sheetViewModel::dismiss,
        )
    }
}
