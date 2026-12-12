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
import com.truckbudget.app.ui.common.messageRes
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
            // The undo offer is already queued in LedgerNotices; the slip just closes.
            is SlipOutcome.Deleted -> sheetViewModel.consumeOutcome()
            SlipOutcome.EntryMissing -> {
                sheetViewModel.consumeOutcome()
                // Its own scope: consuming the outcome restarts this effect.
                scope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.entry_missing))
                }
            }
        }
    }

    // Undo offers queue outside the screen, oldest first, one snackbar at a time. Leaving the
    // tab cancels the snackbar without answering it, so the offer is shown again on return;
    // only Undo, a timeout or a swipe takes it off the queue, and then the next one shows.
    val undoKey = state.undo?.key
    LaunchedEffect(undoKey) {
        if (undoKey == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.entry_deleted),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            ledgerViewModel.undoDelete(undoKey)
        } else {
            ledgerViewModel.dismissUndo(undoKey)
        }
    }

    // Keyed on the queue entry, not the message: two equal messages in a row are both shown.
    val messageKey = state.message?.key
    LaunchedEffect(messageKey) {
        val queued = state.message ?: return@LaunchedEffect
        ledgerViewModel.consumeMessage(queued.key)
        scope.launch {
            when (val message = queued.message) {
                is LedgerMessage.RestoreFailed ->
                    snackbarHostState.showSnackbar(resources.getString(message.reason.restoreFailedRes))
                is LedgerMessage.SaveFailed -> snackbarHostState.showSnackbar(
                    message.reason?.let { reason ->
                        resources.getString(R.string.entry_save_failed, resources.getString(reason.messageRes))
                    } ?: resources.getString(
                        if (message.entryGone) R.string.entry_save_failed_gone else R.string.entry_save_failed_unexpected,
                    ),
                )
                LedgerMessage.DeleteFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.entry_delete_failed))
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
