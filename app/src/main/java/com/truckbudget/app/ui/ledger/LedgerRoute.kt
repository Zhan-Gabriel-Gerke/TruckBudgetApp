package com.truckbudget.app.ui.ledger

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.ui.transaction.TransactionSheetViewModel

/** The ledger destination: wires the ledger and the slip view models to the stateless screen. */
@Composable
fun LedgerRoute(
    onOpenFirstAccount: () -> Unit,
    modifier: Modifier = Modifier,
    ledgerViewModel: LedgerViewModel = hiltViewModel(),
    sheetViewModel: TransactionSheetViewModel = hiltViewModel(),
) {
    val state by ledgerViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var ruleInId by rememberSaveable { mutableStateOf<Long?>(null) }

    LedgerScreen(
        state = state,
        ruleInId = ruleInId,
        onRuleInFinished = { ruleInId = null },
        onAddEntry = sheetViewModel::openNew,
        onEntryClick = sheetViewModel::openEdit,
        onOpenFirstAccount = onOpenFirstAccount,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        recurringActions = remember(ledgerViewModel) {
            RecurringActions(
                onWriteIn = ledgerViewModel::writeDue,
                onSkip = ledgerViewModel::skipDue,
                onStop = ledgerViewModel::stopRepeating,
            )
        },
        searchActions = remember(ledgerViewModel) {
            LedgerSearchActions(
                onOpen = ledgerViewModel::openSearch,
                // An entry edited out of the results never rules in there; it must not do so later
                // either, or the ledger would scroll away from where it was left.
                onClose = {
                    ruleInId = null
                    ledgerViewModel.closeSearch()
                },
                onChange = {
                    ruleInId = null
                    ledgerViewModel.updateSearch(it)
                },
            )
        },
    )

    LedgerSlipHost(
        sheetViewModel = sheetViewModel,
        undo = state.undo,
        message = state.message,
        snackbarHostState = snackbarHostState,
        onUndo = ledgerViewModel::undoDelete,
        onDismissUndo = ledgerViewModel::dismissUndo,
        onConsumeMessage = ledgerViewModel::consumeMessage,
        onSaved = { ruleInId = it },
    )
}
