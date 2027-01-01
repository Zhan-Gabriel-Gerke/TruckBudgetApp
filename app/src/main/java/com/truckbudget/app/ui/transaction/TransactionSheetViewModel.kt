package com.truckbudget.app.ui.transaction

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.InvalidTransactionException
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.domain.service.MoneyParseResult
import com.truckbudget.app.domain.service.MoneyParser
import com.truckbudget.app.domain.service.RecurrenceSchedule
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.ledger.LedgerMessage
import com.truckbudget.app.ui.ledger.LedgerNotices
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The three kinds of entry the slip writes. */
enum class EntryMode(val transactionType: TransactionType) {
    INCOME(TransactionType.INCOME),
    EXPENSE(TransactionType.EXPENSE),
    TRANSFER(TransactionType.TRANSFER),
    ;

    /** The category type this mode picks from, or `null` for a transfer. */
    val categoryType: CategoryType?
        get() = when (this) {
            INCOME -> CategoryType.INCOME
            EXPENSE -> CategoryType.EXPENSE
            TRANSFER -> null
        }

    companion object {
        fun of(type: TransactionType): EntryMode = entries.first { it.transactionType == type }
    }
}

/** One date of a repeating entry. */
data class DueDate(val ruleId: Long, val epochDay: Long)

data class AccountOption(val id: Long, val name: String, val currencyCode: String)

data class CategoryOption(val id: Long, val name: String, val iconKey: String)

/** Which part of the slip a validation failure belongs to, so the message sits next to it. */
enum class SlipField { AMOUNT, ACCOUNT, CATEGORY, TARGET_ACCOUNT, TARGET_AMOUNT, FORM }

/** What happened when the slip closed with a write. */
sealed interface SlipOutcome {
    /** [isDue]: it came from a repeating entry and can be taken back, see [LedgerNotices.dueUndo]. */
    data class Saved(val transactionId: Long, val isNew: Boolean, val isDue: Boolean = false) : SlipOutcome

    /**
     * [transaction] is the deleted row. Its undo offer has already been queued in
     * [LedgerNotices]; this outcome only closes the slip.
     */
    data class Deleted(val transaction: Transaction) : SlipOutcome

    /** The entry asked for no longer exists; the slip stays closed. */
    data object EntryMissing : SlipOutcome
}

data class TransactionSheetUiState(
    val isOpen: Boolean = false,
    /** True while an existing entry is being read for editing. */
    val isLoading: Boolean = false,
    val editingId: Long? = null,
    /** The slip holds a due entry, to be written in with its changes. */
    val isDue: Boolean = false,
    val mode: EntryMode = EntryMode.EXPENSE,
    /** Accounts the entry can be written against: active ones, plus the entry's own if archived. */
    val accounts: List<AccountOption> = emptyList(),
    /** Accounts a transfer can go to: [accounts] without the source account. */
    val targetAccounts: List<AccountOption> = emptyList(),
    /** Categories of the mode's type. Empty for a transfer. */
    val categories: List<CategoryOption> = emptyList(),
    val accountId: Long? = null,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val amountInput: String = "",
    val targetAmountInput: String = "",
    val dateEpochDay: Long = 0,
    val note: String = "",
    /** How a new entry repeats; `null` for once. Always `null` while editing. */
    val repeat: RepeatFrequency? = null,
    val amountError: MoneyParseError? = null,
    val targetAmountError: MoneyParseError? = null,
    /** The repository's verdict on the last save, shown next to [SlipField] of the reason. */
    val validationError: ValidationReason? = null,
    /** The entry vanished or the write failed in a way the person cannot fix on the slip. */
    val unexpectedError: Boolean = false,
    val isSaving: Boolean = false,
    val outcome: SlipOutcome? = null,
) {
    val isEditing: Boolean get() = editingId != null

    /** When a repeating entry comes due next, or `null` if it does not repeat. */
    val nextDueEpochDay: Long?
        get() = repeat?.let { RecurrenceSchedule.nextAfter(it, dateEpochDay, dateEpochDay) }

    val sourceCurrency: String? get() = accounts.firstOrNull { it.id == accountId }?.currencyCode

    val targetCurrency: String?
        get() = targetAccounts.firstOrNull { it.id == targetAccountId }?.currencyCode

    /** A transfer between currencies needs the amount the target account received. */
    val needsTargetAmount: Boolean
        get() = mode == EntryMode.TRANSFER && sourceCurrency != null && targetCurrency != null &&
            sourceCurrency != targetCurrency
}

/** The person's draft, before the account and category lists are joined in. */
private data class SlipForm(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val editingId: Long? = null,
    /** The date of a repeating entry this slip writes in. */
    val due: DueDate? = null,
    /** Archived accounts and category the edited entry already uses; they stay selectable. */
    val keptAccountIds: Set<Long> = emptySet(),
    val keptCategoryId: Long? = null,
    val mode: EntryMode = EntryMode.EXPENSE,
    val accountId: Long? = null,
    val targetAccountId: Long? = null,
    val categoryId: Long? = null,
    val amountInput: String = "",
    val targetAmountInput: String = "",
    val dateEpochDay: Long = 0,
    val note: String = "",
    val repeat: RepeatFrequency? = null,
    val amountError: MoneyParseError? = null,
    val targetAmountError: MoneyParseError? = null,
    val validationError: ValidationReason? = null,
    val unexpectedError: Boolean = false,
    val isSaving: Boolean = false,
    val outcome: SlipOutcome? = null,
)

/**
 * The add/edit slip. Amounts are parsed by [MoneyParser] against the source account's currency
 * (and the target's for the amount received); every write goes through [TransactionRepository],
 * whose [InvalidTransactionException] becomes [TransactionSheetUiState.validationError].
 */
@HiltViewModel
class TransactionSheetViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    private val recurringRepository: RecurringRepository,
    private val clock: Clock,
    private val notices: LedgerNotices,
) : ViewModel() {

    private val form = MutableStateFlow(SlipForm())

    /**
     * Counts slips. Each open and each dismiss starts a new session; async work remembers the
     * session it started in and drops its result if that session has ended, so a late load or
     * save never reopens, closes or marks a later slip.
     */
    private var session = 0L
    private var openJob: Job? = null

    private fun newSession(): Long {
        openJob?.cancel()
        openJob = null
        return ++session
    }

    /**
     * A save failure for slip [token]: shown on the slip if it is still open, otherwise as a
     * ledger message, so a failed write never vanishes with a dismissed slip.
     */
    private fun saveFailed(
        token: Long,
        reason: ValidationReason?,
        entryGone: Boolean = false,
        change: (SlipForm) -> SlipForm,
    ) {
        if (token == session) {
            form.update(change)
        } else {
            notices.post(LedgerMessage.SaveFailed(reason, entryGone))
        }
    }

    /** A failed delete for slip [token]: on the slip if it is still open, else a ledger message. */
    private fun deleteFailed(token: Long) {
        if (token == session) {
            form.update { it.copy(isSaving = false, unexpectedError = true) }
        } else {
            notices.post(LedgerMessage.DeleteFailed)
        }
    }

    /** Applies [change] only while [token] is still the current session. */
    private inline fun updateIfCurrent(token: Long, crossinline change: (SlipForm) -> SlipForm) {
        if (token == session) form.update { change(it) }
    }

    val uiState: StateFlow<TransactionSheetUiState> = combine(
        form,
        accountRepository.observeAll(),
        categoryRepository.observeAll(),
    ) { form, accounts, categories -> buildState(form, accounts, categories) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TransactionSheetUiState(),
        )

    /** Opens a blank slip dated today, on the first active account. */
    fun openNew() {
        val token = newSession()
        openJob = viewModelScope.launch {
            val firstActive = accountRepository.observeAll().first().firstOrNull { !it.isArchived }
            updateIfCurrent(token) {
                SlipForm(
                    isOpen = true,
                    accountId = firstActive?.id,
                    dateEpochDay = LocalDate.now(clock).toEpochDay(),
                )
            }
        }
    }

    /** Opens the slip on the stored entry [transactionId]. */
    fun openEdit(transactionId: Long) {
        val token = newSession()
        form.value = SlipForm(isOpen = true, isLoading = true, editingId = transactionId)
        openJob = viewModelScope.launch {
            val stored = transactionRepository.getById(transactionId)
            if (stored == null) {
                // Struck out elsewhere since the ledger drew it: close and say so.
                updateIfCurrent(token) { SlipForm(outcome = SlipOutcome.EntryMissing) }
                return@launch
            }
            val loaded = formOf(stored).copy(
                editingId = stored.id,
                keptAccountIds = setOfNotNull(stored.accountId, stored.targetAccountId),
                keptCategoryId = stored.categoryId,
            )
            updateIfCurrent(token) { loaded }
        }
    }

    /**
     * Opens the slip on the entry of repeating entry [ruleId] due on [dueEpochDay], to be changed
     * before it is written in. Saving it moves the repeating entry on, which itself stays as it was.
     */
    fun openDue(ruleId: Long, dueEpochDay: Long) {
        val token = newSession()
        val due = DueDate(ruleId, dueEpochDay)
        form.value = SlipForm(isOpen = true, isLoading = true, due = due)
        openJob = viewModelScope.launch {
            val entry = recurringRepository.dueEntry(ruleId, dueEpochDay)
            // Written in or stopped since the ledger drew it: close and say so.
            val loaded = entry?.let { formOf(it).copy(due = due) } ?: SlipForm(outcome = SlipOutcome.EntryMissing)
            updateIfCurrent(token) { loaded }
        }
    }

    /** An open slip filled in with [entry]. */
    private suspend fun formOf(entry: Transaction): SlipForm {
        val source = accountRepository.getById(entry.accountId)
        val target = entry.targetAccountId?.let { accountRepository.getById(it) }
        return SlipForm(
            isOpen = true,
            mode = EntryMode.of(entry.type),
            accountId = entry.accountId,
            targetAccountId = entry.targetAccountId,
            categoryId = entry.categoryId,
            amountInput = source?.let { MoneyFormat.editable(entry.amountMinor, it.currencyCode) }.orEmpty(),
            targetAmountInput = if (source != null && target != null && source.currencyCode != target.currencyCode) {
                MoneyFormat.editable(entry.targetAmountMinor ?: entry.amountMinor, target.currencyCode)
            } else {
                ""
            },
            dateEpochDay = entry.dateEpochDay,
            note = entry.note.orEmpty(),
        )
    }

    /** Closes the slip; whatever it was still loading or saving no longer writes into the form. */
    fun dismiss() {
        newSession()
        form.update { it.copy(isOpen = false, isLoading = false, isSaving = false) }
    }

    /** The ledger has acted on [TransactionSheetUiState.outcome]; the slip closes. */
    fun consumeOutcome() {
        form.update { it.copy(isOpen = false, outcome = null) }
    }

    /** Switching mode drops what no longer applies: the category, or the transfer target. */
    fun onModeChange(mode: EntryMode) = edit {
        if (mode == it.mode) return@edit it
        it.copy(
            mode = mode,
            categoryId = null,
            targetAccountId = if (mode == EntryMode.TRANSFER) it.targetAccountId else null,
            targetAmountInput = if (mode == EntryMode.TRANSFER) it.targetAmountInput else "",
            targetAmountError = null,
            amountError = null,
        )
    }

    fun onAmountChange(input: String) = edit { it.copy(amountInput = input, amountError = null) }

    fun onTargetAmountChange(input: String) =
        edit { it.copy(targetAmountInput = input, targetAmountError = null) }

    fun onAccountChange(accountId: Long) = edit {
        it.copy(
            accountId = accountId,
            targetAccountId = it.targetAccountId.takeIf { target -> target != accountId },
            amountError = null,
            targetAmountError = null,
        )
    }

    fun onTargetAccountChange(accountId: Long) = edit {
        if (accountId == it.accountId) return@edit it
        it.copy(targetAccountId = accountId, targetAmountError = null)
    }

    fun onCategoryChange(categoryId: Long) = edit { it.copy(categoryId = categoryId) }

    fun onDateChange(epochDay: Long) = edit { it.copy(dateEpochDay = epochDay) }

    fun onNoteChange(note: String) = edit { it.copy(note = note) }

    fun onRepeatChange(repeat: RepeatFrequency?) = edit { it.copy(repeat = repeat) }

    /**
     * Parses the amounts and writes the entry. Parse errors stay on the slip; the repository's
     * validation reason, if any, is mapped to [TransactionSheetUiState.validationError]. Nothing
     * here throws.
     */
    fun save() {
        val state = uiState.value
        val current = form.value
        if (current.isSaving || !current.isOpen || current.isLoading) return

        val source = state.accounts.firstOrNull { it.id == current.accountId }
        if (source == null) {
            // Accounts are never deleted, so a chosen account that left the list was archived.
            val reason = if (current.accountId == null) {
                ValidationReason.ACCOUNT_NOT_FOUND
            } else {
                ValidationReason.ACCOUNT_ARCHIVED
            }
            form.update { it.copy(validationError = reason) }
            return
        }
        val amount = MoneyParser.parseMinor(current.amountInput, source.currencyCode)
        val target = if (current.mode == EntryMode.TRANSFER) {
            state.targetAccounts.firstOrNull { it.id == current.targetAccountId }
        } else {
            null
        }
        val targetAmount = if (target != null && target.currencyCode != source.currencyCode) {
            MoneyParser.parseMinor(current.targetAmountInput, target.currencyCode)
        } else {
            null
        }
        val amountError = (amount as? MoneyParseResult.Invalid)?.error
        val targetAmountError = (targetAmount as? MoneyParseResult.Invalid)?.error
        if (amountError != null || targetAmountError != null) {
            form.update {
                it.copy(
                    amountError = amountError,
                    targetAmountError = targetAmountError,
                    validationError = null,
                )
            }
            return
        }

        val isTransfer = current.mode == EntryMode.TRANSFER
        val draft = Transaction(
            id = current.editingId ?: 0L,
            type = current.mode.transactionType,
            amountMinor = (amount as MoneyParseResult.Parsed).minor,
            accountId = source.id,
            targetAccountId = if (isTransfer) current.targetAccountId else null,
            targetAmountMinor = (targetAmount as? MoneyParseResult.Parsed)?.minor,
            categoryId = if (isTransfer) null else current.categoryId,
            dateEpochDay = current.dateEpochDay,
            note = current.note.trim().ifEmpty { null },
        )

        form.update { it.copy(isSaving = true, validationError = null, unexpectedError = false) }
        val token = session
        // Not cancelled on dismiss or when the page is left: a write that has started finishes.
        // A late success is dropped quietly (the entry is in the ledger); a late failure becomes
        // a ledger message.
        viewModelScope.launch {
            withContext(NonCancellable) {
                val editingId = current.editingId
                val due = current.due
                try {
                    val id = when {
                        editingId != null -> {
                            transactionRepository.update(draft)
                            // Taking back what wrote it would now throw this correction away.
                            notices.dropDueUndoOfEntry(editingId)
                            editingId
                        }
                        due != null -> writeDue(due, draft, state)
                        current.repeat != null -> recurringRepository.insertRepeating(draft, current.repeat)
                        else -> transactionRepository.insert(draft)
                    }
                    val outcome = SlipOutcome.Saved(id, isNew = editingId == null, isDue = due != null)
                    updateIfCurrent(token) { it.copy(isSaving = false, outcome = outcome) }
                } catch (error: InvalidTransactionException) {
                    saveFailed(token, error.reason) { it.copy(isSaving = false, validationError = error.reason) }
                } catch (_: CancellationException) {
                    // CancellationException, here from a database that was shut down, is an
                    // IllegalStateException; never report it as a deleted entry.
                    saveFailed(token, null) { it.copy(isSaving = false, unexpectedError = true) }
                } catch (_: IllegalStateException) {
                    // The entry was deleted while the slip was open.
                    saveFailed(token, null, entryGone = true) { it.copy(isSaving = false, unexpectedError = true) }
                } catch (_: RuntimeException) {
                    // A refused id, or the database could not write (a full disk, for one).
                    saveFailed(token, null) { it.copy(isSaving = false, unexpectedError = true) }
                }
            }
        }
    }

    /** Writes [draft] in for [due] and offers to take it back. @throws IllegalStateException If it was no longer due. */
    private suspend fun writeDue(due: DueDate, draft: Transaction, state: TransactionSheetUiState): Long {
        val written = checkNotNull(recurringRepository.writeDue(due.ruleId, due.epochDay, draft))
        notices.offerDueUndo(
            ruleId = due.ruleId,
            dueEpochDay = due.epochDay,
            written = written,
            categoryName = state.categories.firstOrNull { it.id == written.categoryId }?.name,
            targetAccountName = state.targetAccounts.firstOrNull { it.id == written.targetAccountId }?.name,
        )
        return written.id
    }

    /**
     * Deletes the entry being edited. The undo offer goes to [LedgerNotices] whether or not the
     * slip (or its page) is still open when the delete lands, so it is never lost with them.
     */
    fun delete() {
        val id = form.value.editingId ?: return
        if (form.value.isSaving) return
        form.update { it.copy(isSaving = true) }
        val token = session
        viewModelScope.launch {
            withContext(NonCancellable) {
                // A row that is already gone counts as deleted: nothing is left to strike out, so
                // there is no undo offer and no failure message.
                val result: Result<Transaction?> = try {
                    val existing = transactionRepository.getById(id)
                    if (existing == null || !transactionRepository.deleteById(id)) {
                        Result.success(null)
                    } else {
                        Result.success(existing)
                    }
                } catch (_: RuntimeException) {
                    // Including a CancellationException from a database that was shut down:
                    // nothing was deleted, or the delete cannot be confirmed.
                    Result.failure(IllegalStateException("delete failed"))
                }
                val stored = result.getOrNull()
                when {
                    result.isFailure -> deleteFailed(token)
                    stored != null -> {
                        notices.offerUndo(stored)
                        updateIfCurrent(token) { it.copy(isSaving = false, outcome = SlipOutcome.Deleted(stored)) }
                    }
                    else -> updateIfCurrent(token) { it.copy(isSaving = false, outcome = SlipOutcome.EntryMissing) }
                }
            }
        }
    }

    /** Any edit clears the last save's verdict; the person is fixing it. */
    private inline fun edit(crossinline change: (SlipForm) -> SlipForm) {
        form.update { change(it).copy(validationError = null, unexpectedError = false) }
    }

    private fun buildState(
        form: SlipForm,
        accounts: List<Account>,
        categories: List<Category>,
    ): TransactionSheetUiState {
        val selectable = accounts
            .filter { !it.isArchived || it.id in form.keptAccountIds }
            .map { AccountOption(it.id, it.name, it.currencyCode) }
        val categoryType = form.mode.categoryType
        val categoryOptions = if (categoryType == null) {
            emptyList()
        } else {
            categories
                .filter { it.type == categoryType && (!it.isArchived || it.id == form.keptCategoryId) }
                .map { CategoryOption(it.id, it.name, it.iconKey) }
        }
        return TransactionSheetUiState(
            isOpen = form.isOpen,
            isLoading = form.isLoading,
            editingId = form.editingId,
            isDue = form.due != null,
            mode = form.mode,
            accounts = selectable,
            targetAccounts = selectable.filter { it.id != form.accountId },
            categories = categoryOptions,
            accountId = form.accountId,
            targetAccountId = form.targetAccountId,
            categoryId = form.categoryId,
            amountInput = form.amountInput,
            targetAmountInput = form.targetAmountInput,
            dateEpochDay = form.dateEpochDay,
            note = form.note,
            repeat = form.repeat,
            amountError = form.amountError,
            targetAmountError = form.targetAmountError,
            validationError = form.validationError,
            unexpectedError = form.unexpectedError,
            isSaving = form.isSaving,
            outcome = form.outcome,
        )
    }
}

/** The part of the slip each validation reason belongs to. */
val ValidationReason.field: SlipField
    get() = when (this) {
        ValidationReason.AMOUNT_NOT_POSITIVE -> SlipField.AMOUNT
        ValidationReason.ACCOUNT_NOT_FOUND,
        ValidationReason.ACCOUNT_ARCHIVED,
        -> SlipField.ACCOUNT
        ValidationReason.MISSING_CATEGORY,
        ValidationReason.CATEGORY_ARCHIVED,
        ValidationReason.CATEGORY_TYPE_MISMATCH,
        -> SlipField.CATEGORY
        ValidationReason.MISSING_TARGET_ACCOUNT,
        ValidationReason.SAME_ACCOUNT_TRANSFER,
        ValidationReason.TARGET_ACCOUNT_ARCHIVED,
        -> SlipField.TARGET_ACCOUNT
        ValidationReason.TARGET_AMOUNT_NOT_POSITIVE,
        ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH,
        ValidationReason.MISSING_TARGET_AMOUNT,
        -> SlipField.TARGET_AMOUNT
        ValidationReason.UNEXPECTED_TARGET_ACCOUNT,
        ValidationReason.UNEXPECTED_TARGET_AMOUNT,
        ValidationReason.UNEXPECTED_CATEGORY,
        -> SlipField.FORM
    }
