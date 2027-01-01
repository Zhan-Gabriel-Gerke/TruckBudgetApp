package com.truckbudget.app.ui.spending

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.ui.ledger.LedgerSlipHost
import com.truckbudget.app.ui.transaction.TransactionSheetViewModel

/**
 * The drill-down destination: one category's entries. An entry opens the same slip as on the
 * ledger; a delete can be undone here.
 */
@Composable
fun CategoryTransactionsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoryTransactionsViewModel = hiltViewModel(),
    sheetViewModel: TransactionSheetViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    CategoryTransactionsScreen(
        state = state,
        onBack = onBack,
        onEntryClick = sheetViewModel::openEdit,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )

    LedgerSlipHost(
        sheetViewModel = sheetViewModel,
        undo = state.undo,
        message = state.message,
        snackbarHostState = snackbarHostState,
        onUndo = viewModel::undoDelete,
        onDismissUndo = viewModel::dismissUndo,
        onConsumeMessage = viewModel::consumeMessage,
    )
}
