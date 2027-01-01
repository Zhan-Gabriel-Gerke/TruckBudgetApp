package com.truckbudget.app.ui.ledger

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.R
import com.truckbudget.app.ui.common.messageRes
import com.truckbudget.app.ui.common.restoreFailedRes
import com.truckbudget.app.ui.common.writeInFailedRes
import com.truckbudget.app.ui.transaction.SlipActions
import com.truckbudget.app.ui.transaction.SlipOutcome
import com.truckbudget.app.ui.transaction.TransactionSheet
import com.truckbudget.app.ui.transaction.TransactionSheetViewModel
import com.truckbudget.app.data.repo.InvalidTransactionException
import com.truckbudget.app.data.repo.TransactionRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The entry slip with everything that follows from it: its outcomes, the undo offers for deleted
 * entries and the ledger's messages, all as snackbars on [snackbarHostState]. Used by every page
 * that lets an entry be edited, so a delete can be undone where it happened.
 *
 * [onSaved] receives the id of an entry that was just written.
 */
@Composable
internal fun LedgerSlipHost(
    sheetViewModel: TransactionSheetViewModel,
    undo: EntryUndo?,
    message: QueuedMessage?,
    snackbarHostState: SnackbarHostState,
    onUndo: (Long) -> Unit,
    onDismissUndo: (Long) -> Unit,
    onConsumeMessage: (Long) -> Unit,
    onSaved: (Long) -> Unit = {},
) {
    val sheet by sheetViewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    LaunchedEffect(sheet.outcome) {
        when (val outcome = sheet.outcome) {
            null -> Unit
            is SlipOutcome.Saved -> {
                onSaved(outcome.transactionId)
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
    // page cancels the snackbar without answering it, so the offer is shown again on return;
    // only Undo, a timeout or a swipe takes it off the queue, and then the next one shows.
    val undoKey = undo?.key
    LaunchedEffect(undoKey) {
        if (undoKey == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.entry_deleted),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) onUndo(undoKey) else onDismissUndo(undoKey)
    }

    // Keyed on the queue entry, not the message: two equal messages in a row are both shown.
    val messageKey = message?.key
    LaunchedEffect(messageKey) {
        val queued = message ?: return@LaunchedEffect
        onConsumeMessage(queued.key)
        scope.launch {
            when (val item = queued.message) {
                is LedgerMessage.RestoreFailed ->
                    snackbarHostState.showSnackbar(resources.getString(item.reason.restoreFailedRes))
                is LedgerMessage.SaveFailed -> snackbarHostState.showSnackbar(
                    item.reason?.let { reason ->
                        resources.getString(R.string.entry_save_failed, resources.getString(reason.messageRes))
                    } ?: resources.getString(
                        if (item.entryGone) R.string.entry_save_failed_gone else R.string.entry_save_failed_unexpected,
                    ),
                )
                is LedgerMessage.WriteInFailed ->
                    snackbarHostState.showSnackbar(resources.getString(item.reason.writeInFailedRes))
                LedgerMessage.RepeatChangeFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.repeat_change_failed))
                LedgerMessage.DeleteFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.entry_delete_failed))
            }
        }
    }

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
                    onRepeatChange = sheetViewModel::onRepeatChange,
                    onSave = sheetViewModel::save,
                    onDelete = sheetViewModel::delete,
                )
            },
            onDismiss = sheetViewModel::dismiss,
        )
    }
}

/**
 * Writes the entry of undo offer [key] back with [TransactionRepository.restoreDeleted]: same
 * id, same `created_at_utc`, so it returns to its place in the day, and archived references it
 * already had still pass. If it is refused, the entry stays deleted and a message says why.
 * Leaving the page does not cancel it: the offer is already off the queue.
 */
internal suspend fun restoreUndoneEntry(
    notices: LedgerNotices,
    transactionRepository: TransactionRepository,
    key: Long,
): Unit = withContext(NonCancellable) {
    val transaction = notices.takeUndo(key) ?: return@withContext
    try {
        transactionRepository.restoreDeleted(transaction)
    } catch (error: InvalidTransactionException) {
        notices.post(LedgerMessage.RestoreFailed(error.reason))
    } catch (_: IllegalArgumentException) {
        notices.post(LedgerMessage.RestoreFailed(null))
    } catch (_: RuntimeException) {
        // The row is already there, or the database refused the write or was shut down.
        notices.post(LedgerMessage.RestoreFailed(null))
    }
}
