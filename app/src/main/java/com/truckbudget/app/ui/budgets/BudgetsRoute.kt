package com.truckbudget.app.ui.budgets

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.truckbudget.app.R
import java.time.YearMonth
import kotlinx.coroutines.launch

/** The budgets destination: wires [BudgetsViewModel] to the stateless page and the slip. */
@Composable
fun BudgetsRoute(
    onOpenFirstAccount: () -> Unit,
    onOpenSpending: (YearMonth, String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BudgetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // Undo offers queue in the view model, oldest first, one snackbar at a time. Leaving the tab
    // cancels the snackbar without answering it, so the offer shows again on return; only Undo,
    // a timeout or a swipe takes it off the queue.
    val undo = state.pendingUndo
    LaunchedEffect(undo?.key) {
        if (undo == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.budget_deleted, undo.categoryName),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(undo.key) else viewModel.dismissUndo(undo.key)
    }

    // Keyed on the queue entry, not the message: two equal messages in a row are both shown.
    val queued = state.message
    LaunchedEffect(queued?.key) {
        if (queued == null) return@LaunchedEffect
        viewModel.consumeMessage(queued.key)
        val text = resources.getString(
            when (queued.message) {
                BudgetsMessage.SaveFailed -> R.string.budget_save_failed
                BudgetsMessage.DeleteFailed -> R.string.budget_delete_failed
                BudgetsMessage.RestoreFailed -> R.string.budget_restore_failed
                BudgetsMessage.BudgetGone -> R.string.budget_gone
                BudgetsMessage.CopyFailed -> R.string.budgets_copy_failed
            },
        )
        // Its own scope: consuming the message restarts this effect.
        scope.launch { snackbarHostState.showSnackbar(text) }
    }

    BudgetsScreen(
        state = state,
        actions = remember(viewModel, onOpenFirstAccount, onOpenSpending) {
            BudgetsActions(
                onPreviousMonth = viewModel::previousMonth,
                onNextMonth = viewModel::nextMonth,
                onCurrentMonth = viewModel::showCurrentMonth,
                onCurrencyChange = viewModel::selectCurrency,
                onAddBudget = viewModel::startCreate,
                onEditBudget = viewModel::startEdit,
                onOpenFirstAccount = onOpenFirstAccount,
                onCopyPreviousMonth = viewModel::copyPreviousMonth,
                onOpenSpending = onOpenSpending,
            )
        },
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )

    state.editor?.let { editor ->
        BudgetSheet(
            editor = editor,
            actions = remember(viewModel) {
                BudgetSlipActions(
                    onCategoryChange = viewModel::onCategoryChange,
                    onLimitChange = viewModel::onLimitChange,
                    onSave = viewModel::save,
                    onDelete = viewModel::delete,
                    onDismiss = viewModel::dismissEditor,
                )
            },
        )
    }
}
