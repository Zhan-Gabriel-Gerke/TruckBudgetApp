package com.truckbudget.app.ui.accounts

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
import kotlinx.coroutines.launch

/**
 * The accounts destination. With [openEditorOnStart] (from the ledger's empty state) the new
 * account form opens once on arrival.
 */
@Composable
fun AccountsRoute(
    openEditorOnStart: Boolean,
    modifier: Modifier = Modifier,
    viewModel: AccountsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    var editorOpenedOnStart by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openEditorOnStart) {
        if (openEditorOnStart && !editorOpenedOnStart) {
            editorOpenedOnStart = true
            viewModel.startCreate()
        }
    }

    // Undo offers queue in the view model, oldest first, one snackbar at a time. Leaving the tab
    // cancels the snackbar without answering it, so the offer is shown again on return; only
    // Undo, a timeout or a swipe takes it off the queue, and then the next one shows.
    // Keyed on the offer's own key, so a new offer always gets its own snackbar.
    LaunchedEffect(state.pendingUndo?.key) {
        val pending = state.pendingUndo ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = resources.getString(R.string.account_archived, pending.name),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoArchive(pending.accountId)
        } else {
            viewModel.dismissArchiveUndo(pending.accountId)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        viewModel.consumeMessage()
        scope.launch {
            when (message) {
                is AccountsMessage.Restored ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.account_restored, message.name))
                AccountsMessage.SaveFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.account_save_failed))
            }
        }
    }

    AccountsScreen(
        state = state,
        actions = remember(viewModel) {
            AccountsActions(
                onAdd = viewModel::startCreate,
                onEdit = viewModel::startEdit,
                onToggleArchived = viewModel::toggleArchived,
                onRestore = viewModel::restore,
            )
        },
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )

    state.editor?.let { editor ->
        AccountEditorSheet(
            editor = editor,
            actions = remember(viewModel) {
                AccountEditorActions(
                    onNameChange = viewModel::onNameChange,
                    onTypeChange = viewModel::onTypeChange,
                    onCurrencyChange = viewModel::onCurrencyChange,
                    onInitialBalanceChange = viewModel::onInitialBalanceChange,
                    onSave = viewModel::save,
                    onArchive = viewModel::requestArchive,
                    onDismiss = viewModel::dismissEditor,
                )
            },
        )
    }

    state.archiveCandidate?.let { candidate ->
        ArchiveDialog(
            name = candidate.name,
            onConfirm = viewModel::confirmArchive,
            onDismiss = viewModel::cancelArchive,
        )
    }
}
