package com.truckbudget.app.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.domain.service.MoneyParseResult
import com.truckbudget.app.domain.service.MoneyParser
import com.truckbudget.app.ui.common.MoneyFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActiveAccountRow(
    val id: Long,
    val name: String,
    val type: AccountType,
    val currencyCode: String,
    val balanceMinor: Long,
)

data class ArchivedAccountRow(
    val id: Long,
    val name: String,
    val type: AccountType,
    val currencyCode: String,
)

/** Why the currency on the account form was refused. */
enum class CurrencyError {
    /** The repository refused the change: the account has entries, or the scale differs. */
    LOCKED,
}

/** The open account form. [id] is `null` for a new account. */
data class AccountEditorState(
    val id: Long? = null,
    val name: String = "",
    val type: AccountType = AccountType.CARD,
    val currencyCode: String = "",
    val initialBalanceInput: String = "",
    val nameError: Boolean = false,
    val balanceError: MoneyParseError? = null,
    val currencyError: CurrencyError? = null,
    val isSaving: Boolean = false,
    /** The stored account, kept so its archived flag and creation time survive an update. */
    internal val stored: Account? = null,
) {
    val isNew: Boolean get() = id == null
}

/** An account just archived, which the person can still bring back with one tap. */
data class ArchiveUndo(val accountId: Long, val name: String)

/** One-off notices shown in a snackbar. */
sealed interface AccountsMessage {
    data class Restored(val name: String) : AccountsMessage

    data object SaveFailed : AccountsMessage
}

data class AccountsUiState(
    val isLoading: Boolean = true,
    val active: List<ActiveAccountRow> = emptyList(),
    val archived: List<ArchivedAccountRow> = emptyList(),
    val showArchived: Boolean = false,
    val editor: AccountEditorState? = null,
    /** The account waiting for the archive confirmation. */
    val archiveCandidate: ActiveAccountRow? = null,
    val message: AccountsMessage? = null,
    /**
     * The undo offer for the last archive. Held here rather than in the screen so that it
     * survives a trip to another tab; the screen shows it until it is taken or let go.
     */
    val pendingUndo: ArchiveUndo? = null,
)

private data class AccountsLocal(
    val showArchived: Boolean = false,
    val editor: AccountEditorState? = null,
    val archiveCandidateId: Long? = null,
    val message: AccountsMessage? = null,
    val pendingUndo: ArchiveUndo? = null,
)

/**
 * Accounts: live balances, the account form, archive and restore. The repository's
 * `IllegalArgumentException`s become field errors or a message; none escapes.
 */
@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val local = MutableStateFlow(AccountsLocal())

    val uiState: StateFlow<AccountsUiState> = combine(
        accountRepository.observeActiveWithBalance(),
        accountRepository.observeAll(),
        local,
    ) { active, all, local ->
        val activeRows = active.map {
            ActiveAccountRow(
                id = it.account.id,
                name = it.account.name,
                type = it.account.type,
                currencyCode = it.account.currencyCode,
                balanceMinor = it.currentBalanceMinor,
            )
        }
        AccountsUiState(
            isLoading = false,
            active = activeRows,
            archived = all.filter { it.isArchived }
                .map { ArchivedAccountRow(it.id, it.name, it.type, it.currencyCode) },
            showArchived = local.showArchived,
            editor = local.editor,
            archiveCandidate = activeRows.firstOrNull { it.id == local.archiveCandidateId },
            message = local.message,
            pendingUndo = local.pendingUndo,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountsUiState(),
    )

    fun toggleArchived() = local.update { it.copy(showArchived = !it.showArchived) }

    /** Opens a blank form with the default currency from the settings preselected. */
    fun startCreate() {
        viewModelScope.launch {
            val defaultCurrency = userPreferencesRepository.userPreferences.first().defaultCurrencyCode
                .takeIf(CurrencyScale::isValid) ?: FALLBACK_CURRENCY
            local.update { it.copy(editor = AccountEditorState(currencyCode = defaultCurrency)) }
        }
    }

    fun startEdit(accountId: Long) {
        viewModelScope.launch {
            val account = accountRepository.getById(accountId) ?: return@launch
            local.update {
                it.copy(
                    editor = AccountEditorState(
                        id = account.id,
                        name = account.name,
                        type = account.type,
                        currencyCode = account.currencyCode,
                        initialBalanceInput = MoneyFormat.editable(
                            account.initialBalanceMinor,
                            account.currencyCode,
                        ),
                        stored = account,
                    ),
                )
            }
        }
    }

    fun dismissEditor() = local.update { it.copy(editor = null) }

    fun onNameChange(name: String) = editEditor { it.copy(name = name, nameError = false) }

    fun onTypeChange(type: AccountType) = editEditor { it.copy(type = type) }

    fun onCurrencyChange(code: String) = editEditor {
        it.copy(currencyCode = code, currencyError = null, balanceError = null)
    }

    fun onInitialBalanceChange(input: String) =
        editEditor { it.copy(initialBalanceInput = input, balanceError = null) }

    /** Validates the form and writes the account. A blank starting balance means 0. */
    fun save() {
        val editor = local.value.editor ?: return
        if (editor.isSaving) return
        val nameError = editor.name.isBlank()
        val balance = if (editor.initialBalanceInput.isBlank()) {
            MoneyParseResult.Parsed(0L)
        } else {
            MoneyParser.parseMinor(editor.initialBalanceInput, editor.currencyCode)
        }
        val balanceError = (balance as? MoneyParseResult.Invalid)?.error
        if (nameError || balanceError != null) {
            editEditor { it.copy(nameError = nameError, balanceError = balanceError) }
            return
        }
        val initialMinor = (balance as MoneyParseResult.Parsed).minor
        editEditor { it.copy(isSaving = true) }
        viewModelScope.launch {
            val stored = editor.stored
            try {
                if (stored == null) {
                    accountRepository.insert(
                        Account(
                            name = editor.name.trim(),
                            type = editor.type,
                            currencyCode = editor.currencyCode,
                            initialBalanceMinor = initialMinor,
                        ),
                    )
                } else {
                    accountRepository.update(
                        stored.copy(
                            name = editor.name.trim(),
                            type = editor.type,
                            currencyCode = editor.currencyCode,
                            initialBalanceMinor = initialMinor,
                        ),
                    )
                }
                local.update { it.copy(editor = null) }
            } catch (_: IllegalArgumentException) {
                val currencyChanged = stored != null && stored.currencyCode != editor.currencyCode
                if (currencyChanged) {
                    editEditor { it.copy(isSaving = false, currencyError = CurrencyError.LOCKED) }
                } else {
                    editEditor { it.copy(isSaving = false) }
                    local.update { it.copy(message = AccountsMessage.SaveFailed) }
                }
            } catch (_: IllegalStateException) {
                local.update { it.copy(editor = null, message = AccountsMessage.SaveFailed) }
            }
        }
    }

    /** Asks for confirmation before archiving the account open in the form. */
    fun requestArchive() {
        val id = local.value.editor?.id ?: return
        local.update { it.copy(archiveCandidateId = id) }
    }

    fun cancelArchive() = local.update { it.copy(archiveCandidateId = null) }

    fun confirmArchive() {
        val candidate = uiState.value.archiveCandidate ?: return
        viewModelScope.launch {
            try {
                accountRepository.archive(candidate.id)
                local.update {
                    it.copy(
                        archiveCandidateId = null,
                        editor = null,
                        pendingUndo = ArchiveUndo(candidate.id, candidate.name),
                    )
                }
            } catch (_: IllegalStateException) {
                local.update {
                    it.copy(archiveCandidateId = null, editor = null, message = AccountsMessage.SaveFailed)
                }
            }
        }
    }

    /** Takes the undo offer: the archived account comes back. */
    fun undoArchive() {
        val pending = local.value.pendingUndo ?: return
        local.update { it.copy(pendingUndo = null) }
        restore(pending.accountId)
    }

    /** The undo offer timed out or was swiped away; the account stays archived. */
    fun dismissArchiveUndo() = local.update { it.copy(pendingUndo = null) }

    /** Brings an archived account back to the ledger. */
    fun restore(accountId: Long) {
        viewModelScope.launch {
            val account = accountRepository.getById(accountId) ?: return@launch
            val message: AccountsMessage = try {
                accountRepository.update(account.copy(isArchived = false))
                AccountsMessage.Restored(account.name)
            } catch (_: IllegalArgumentException) {
                AccountsMessage.SaveFailed
            } catch (_: IllegalStateException) {
                AccountsMessage.SaveFailed
            }
            local.update { it.copy(message = message) }
        }
    }

    fun consumeMessage() = local.update { it.copy(message = null) }

    private inline fun editEditor(crossinline change: (AccountEditorState) -> AccountEditorState) {
        local.update { state -> state.copy(editor = state.editor?.let(change)) }
    }

    private companion object {
        const val FALLBACK_CURRENCY = "USD"
    }
}
