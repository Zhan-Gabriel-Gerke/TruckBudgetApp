package com.truckbudget.app.ui.budgets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.db.entity.BudgetWithSpent
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.BudgetRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.service.BudgetProgressCalculator
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.domain.service.MoneyParseResult
import com.truckbudget.app.domain.service.MoneyParser
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.common.MoneyFormat
import com.truckbudget.app.ui.common.defaultPageCurrency
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One ruled budget line: a category's limit for the month and what was spent against it. */
data class BudgetLine(
    val id: Long,
    val categoryId: Long,
    val categoryName: String,
    val categoryIconKey: String,
    val isCategoryArchived: Boolean,
    /** Never negative (see [BudgetProgressCalculator]). */
    val spentMinor: Long,
    val limitMinor: Long,
    /** Negative once the limit is passed. */
    val remainingMinor: Long,
    val isOverBudget: Boolean,
)

/** An active expense category that has no budget yet for the month and currency. */
data class BudgetCategoryOption(val id: Long, val name: String, val iconKey: String)

/** Why the limit on the budget slip was refused before anything was written. */
sealed interface LimitError {
    data class Unreadable(val error: MoneyParseError) : LimitError

    /** Zero or negative: a limit must be more than zero. */
    data object NotPositive : LimitError
}

/** Why a write from the slip failed, shown on the slip while it is open. */
enum class BudgetFailure {
    /** The repository refused the budget, e.g. its category was archived meanwhile. */
    REJECTED,

    /** The write failed in a way the person cannot fix on the slip. */
    UNEXPECTED,

    /** The delete failed; the budget is still there. */
    DELETE_FAILED,
}

/** The open budget slip. [budgetId] is `null` for a new budget. */
data class BudgetEditorState(
    val budgetId: Long? = null,
    val month: YearMonth,
    val currencyCode: String,
    /** Categories a new budget can take. Empty while editing: the category is fixed then. */
    val categories: List<BudgetCategoryOption> = emptyList(),
    val categoryId: Long? = null,
    /** The category's name and icon, shown while editing. */
    val categoryName: String? = null,
    val categoryIconKey: String? = null,
    val limitInput: String = "",
    val limitError: LimitError? = null,
    val categoryMissing: Boolean = false,
    val failure: BudgetFailure? = null,
    val isSaving: Boolean = false,
) {
    val isNew: Boolean get() = budgetId == null
}

/** A deleted budget that can still be written back. [key] tells offers apart. */
data class BudgetUndo(val key: Long, val budget: MonthlyBudget, val categoryName: String)

/** One-off notices of the budgets page, shown in a snackbar. */
sealed interface BudgetsMessage {
    /** A save finished failing after its slip had closed. */
    data object SaveFailed : BudgetsMessage

    /** A delete finished failing after its slip had closed; the budget is still there. */
    data object DeleteFailed : BudgetsMessage

    /** An undo was refused, e.g. because the category has been archived since. */
    data object RestoreFailed : BudgetsMessage

    /** The budget being edited was deleted elsewhere. */
    data object BudgetGone : BudgetsMessage

    /** Copying last month's limits failed; nothing was copied. */
    data object CopyFailed : BudgetsMessage
}

/** One queued message. [key] tells apart two equal messages, so each is shown. */
data class QueuedBudgetMessage(val key: Long, val message: BudgetsMessage)

/** The month and currency the page shows, and what the person can switch between. */
data class BudgetsPage(
    /** Any account, including archived accounts whose history remains reportable. */
    val hasAccounts: Boolean = false,
    /** New limits require an active account in this currency; archived history stays readable. */
    val canCreateBudget: Boolean = false,
    val month: YearMonth? = null,
    /** The month "today" falls in. */
    val currentMonth: YearMonth? = null,
    /** Currencies of all accounts, archived included, in account order. */
    val currencies: List<String> = emptyList(),
    /** `null` only when there are no accounts. Everything on the page is in this currency. */
    val currencyCode: String? = null,
    /** Budgets of the month in [currencyCode], in category order. */
    val lines: List<BudgetLine> = emptyList(),
    /** Active expense categories without a budget for the month and currency. */
    val openCategories: List<BudgetCategoryOption> = emptyList(),
    /** Every expense of the month in the currency, budgeted or not; transfers excluded. */
    val totalSpentMinor: Long = 0L,
    /** The sum of the budget limits of the month in the currency. */
    val totalBudgetedMinor: Long = 0L,
    /** What was spent in categories that have a budget this month. */
    val budgetedSpentMinor: Long = 0L,
    /** What was spent in categories without a budget this month: not part of Left. */
    val unbudgetedSpentMinor: Long = 0L,
    /**
     * How many of last month's limits in the currency could be copied into this month: their
     * category is still active and has no limit here yet.
     */
    val copyableFromPreviousMonth: Int = 0,
) {
    val isCurrentMonth: Boolean get() = month == currentMonth

    /**
     * The limits minus what was spent against them: only categories with a budget count, so an
     * unbudgeted expense never eats into what is left. Negative when the budgets are over in
     * total.
     */
    val totalRemainingMinor: Long get() = totalBudgetedMinor - budgetedSpentMinor
}

data class BudgetsUiState(
    val isLoading: Boolean = true,
    /** The month's figures could not be read or are too large to add up exactly. */
    val isError: Boolean = false,
    val page: BudgetsPage = BudgetsPage(),
    val editor: BudgetEditorState? = null,
    /** The oldest deleted budget that can still be written back. */
    val pendingUndo: BudgetUndo? = null,
    /** How many offers wait behind [pendingUndo]. */
    val queuedUndos: Int = 0,
    /** The oldest message not yet shown. */
    val message: QueuedBudgetMessage? = null,
)

/** The person's choices; `null` follows the default (the current month, the default currency). */
private data class Selection(val month: YearMonth? = null, val currencyCode: String? = null)

private data class PageContext(
    val hasAccounts: Boolean,
    val canCreateBudget: Boolean,
    val month: YearMonth,
    val currentMonth: YearMonth,
    val currencies: List<String>,
    val currencyCode: String?,
)

private data class PageData(
    val context: PageContext,
    val budgets: List<BudgetWithSpent>,
    val expenses: List<CategoryExpense>,
    val categories: List<Category>,
    /** Budgets of the month before, every currency: the source for copying limits. */
    val previousBudgets: List<MonthlyBudget>,
    val isError: Boolean = false,
)

private data class BudgetsLocal(
    val editor: BudgetEditorState? = null,
    val undoQueue: List<BudgetUndo> = emptyList(),
    val messages: List<QueuedBudgetMessage> = emptyList(),
)

/**
 * The budgets page: one month, one currency. Budgets with what was spent against them, the
 * month's spending totals for the head, and the budget slip. Spending per category lives on the
 * spending page. Money stays in `Long`
 * minor units; nothing is summed across currencies. Repository failures become slip errors or
 * messages, never crashes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BudgetsViewModel @Inject constructor(
    accountRepository: AccountRepository,
    private val budgetRepository: BudgetRepository,
    categoryRepository: CategoryRepository,
    transactionRepository: TransactionRepository,
    userPreferencesRepository: UserPreferencesRepository,
    localDays: LocalDays,
) : ViewModel() {

    private val selection = MutableStateFlow(Selection())
    private val local = MutableStateFlow(BudgetsLocal())
    private var nextKey = 1L

    /**
     * Counts slips. Each open and each dismiss starts a new session; a write remembers the
     * session it started in, so a late result never closes or marks a later slip, and a late
     * failure becomes a message instead of vanishing.
     */
    private var session = 0L

    private val context: Flow<PageContext> = combine(
        accountRepository.observeAll(),
        userPreferencesRepository.userPreferences,
        localDays.today(),
        selection,
    ) { accounts, preferences, today, selected ->
        val active = accounts.filter { !it.isArchived }
        // Archiving never erases history: archived currencies stay selectable for budgets/charts.
        val currencies = accounts.map { it.currencyCode }.distinct()
        val currentMonth = YearMonth.from(today)
        val currencyCode = selected.currencyCode?.takeIf { it in currencies }
            ?: defaultCurrency(active.ifEmpty { accounts }, preferences.defaultCurrencyCode)
        PageContext(
            hasAccounts = accounts.isNotEmpty(),
            canCreateBudget = active.any { it.currencyCode == currencyCode },
            month = selected.month ?: currentMonth,
            currentMonth = currentMonth,
            currencies = currencies,
            currencyCode = currencyCode,
        )
    }.distinctUntilChanged()

    private val data: Flow<PageData> = context.flatMapLatest { ctx ->
        val currency = ctx.currencyCode
        if (currency == null) {
            flowOf(PageData(ctx, emptyList(), emptyList(), emptyList(), emptyList()))
        } else {
            combine(
                budgetRepository.observeForMonth(ctx.month.toString()),
                transactionRepository.observeExpensesByCategory(
                    currencyCode = currency,
                    startEpochDay = ctx.month.atDay(1).toEpochDay(),
                    endEpochDay = ctx.month.atEndOfMonth().toEpochDay(),
                ),
                categoryRepository.observeAll(),
                budgetRepository.observeBudgetsForMonth(ctx.month.minusMonths(1).toString()),
            ) { budgets, expenses, categories, previous -> PageData(ctx, budgets, expenses, categories, previous) }
                .catch { error ->
                    // An unreadable month, or totals past a Long: an error page, never a crash.
                    if (error is CancellationException) throw error
                    emit(PageData(ctx, emptyList(), emptyList(), emptyList(), emptyList(), isError = true))
                }
        }
    }

    val uiState: StateFlow<BudgetsUiState> = combine(data, local) { data, local ->
        val built = if (data.isError) {
            null
        } else {
            try {
                buildPage(
                    hasAccounts = data.context.hasAccounts,
                    canCreateBudget = data.context.canCreateBudget,
                    month = data.context.month,
                    currentMonth = data.context.currentMonth,
                    currencies = data.context.currencies,
                    currencyCode = data.context.currencyCode,
                    budgets = data.budgets,
                    expenses = data.expenses,
                    categories = data.categories,
                    previousBudgets = data.previousBudgets,
                )
            } catch (_: ArithmeticException) {
                // A total past a Long: say so rather than show a wrapped figure.
                null
            }
        }
        val page = built ?: BudgetsPage(
            hasAccounts = data.context.hasAccounts,
            month = data.context.month,
            currentMonth = data.context.currentMonth,
            currencies = data.context.currencies,
            currencyCode = data.context.currencyCode,
        )
        BudgetsUiState(
            isLoading = false,
            isError = built == null,
            page = page,
            editor = local.editor?.let { editor ->
                if (editor.isNew && editor.month == page.month && editor.currencyCode == page.currencyCode) {
                    editor.copy(categories = page.openCategories)
                } else {
                    editor
                }
            },
            pendingUndo = local.undoQueue.firstOrNull(),
            queuedUndos = (local.undoQueue.size - 1).coerceAtLeast(0),
            message = local.messages.firstOrNull(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BudgetsUiState(),
    )

    // region month and currency

    fun previousMonth() = moveMonth(-1)

    fun nextMonth() = moveMonth(1)

    /** Back to the current month; from then on the page follows it across midnight. */
    fun showCurrentMonth() = selection.update { it.copy(month = null) }

    private fun moveMonth(months: Long) {
        val current = uiState.value.page.currentMonth ?: return
        // From the chosen month, not the one on screen: two quick taps move two months even
        // when the first month's figures have not arrived yet. Landing on the current month
        // goes back to following "today", so a month rollover moves the page on by itself.
        selection.update { selected ->
            val target = (selected.month ?: current).plusMonths(months)
            selected.copy(month = target.takeIf { it != current })
        }
    }

    fun selectCurrency(currencyCode: String) = selection.update { it.copy(currencyCode = currencyCode) }

    /**
     * Copies last month's limits in the shown currency into the shown month. Limits whose
     * category has been archived, or that this month already has, are left out; a failure
     * becomes a message.
     */
    fun copyPreviousMonth() {
        val page = uiState.value.page
        if (!page.canCreateBudget || page.copyableFromPreviousMonth == 0) return
        val month = page.month ?: return
        val currency = page.currencyCode ?: return
        viewModelScope.launch {
            try {
                budgetRepository.copyFromPreviousMonth(month.toString(), currency)
            } catch (_: RuntimeException) {
                currentCoroutineContext().ensureActive()
                post(BudgetsMessage.CopyFailed)
            }
        }
    }

    // endregion

    // region slip

    /** Opens a blank slip for the shown month and currency, if an active account exists. */
    fun startCreate() {
        val page = uiState.value.page
        if (!page.canCreateBudget) return
        val month = page.month ?: return
        val currency = page.currencyCode ?: return
        session++
        local.update {
            it.copy(
                editor = BudgetEditorState(
                    month = month,
                    currencyCode = currency,
                    categories = page.openCategories,
                ),
            )
        }
    }

    /** Opens the slip on budget [budgetId] of the shown month and currency. */
    fun startEdit(budgetId: Long) {
        val page = uiState.value.page
        val line = page.lines.firstOrNull { it.id == budgetId } ?: return
        val month = page.month ?: return
        val currency = page.currencyCode ?: return
        session++
        local.update {
            it.copy(
                editor = BudgetEditorState(
                    budgetId = line.id,
                    month = month,
                    currencyCode = currency,
                    categoryId = line.categoryId,
                    categoryName = line.categoryName,
                    categoryIconKey = line.categoryIconKey,
                    limitInput = MoneyFormat.editable(line.limitMinor, currency),
                ),
            )
        }
    }

    /** Closes the slip; a write already started still finishes, but no longer marks the slip. */
    fun dismissEditor() {
        session++
        local.update { it.copy(editor = null) }
    }

    fun onCategoryChange(categoryId: Long) = editEditor {
        if (!it.isNew) it else it.copy(categoryId = categoryId, categoryMissing = false)
    }

    fun onLimitChange(input: String) = editEditor { it.copy(limitInput = input, limitError = null) }

    /**
     * Parses the limit with [MoneyParser.parseMinor] in the slip's currency and writes the budget
     * through [BudgetRepository.upsert]. Parse errors and a missing category stay on the slip.
     */
    fun save() {
        val editor = local.value.editor ?: return
        if (editor.isSaving) return
        val categoryId = editor.categoryId
        val parsed = MoneyParser.parseMinor(editor.limitInput, editor.currencyCode)
        val limitError = when (parsed) {
            is MoneyParseResult.Invalid -> LimitError.Unreadable(parsed.error)
            is MoneyParseResult.Parsed -> if (parsed.minor <= 0) LimitError.NotPositive else null
        }
        if (limitError != null || categoryId == null) {
            editEditor { it.copy(limitError = limitError, categoryMissing = categoryId == null) }
            return
        }
        val limitMinor = (parsed as MoneyParseResult.Parsed).minor
        val budget = MonthlyBudget(
            id = editor.budgetId ?: 0L,
            categoryId = categoryId,
            yearMonth = editor.month.toString(),
            currencyCode = editor.currencyCode,
            limitMinor = limitMinor,
        )
        local.update { state ->
            state.copy(editor = state.editor?.copy(isSaving = true, failure = null))
        }
        val token = session
        // Not cancelled on dismiss: a write that has started finishes.
        viewModelScope.launch {
            try {
                budgetRepository.upsert(budget)
                if (token == session) {
                    session++
                    local.update { it.copy(editor = null) }
                }
            } catch (_: CancellationException) {
                // A CancellationException is an IllegalStateException; never report it as a
                // missing budget. This coroutine's own cancellation goes on up.
                currentCoroutineContext().ensureActive()
                writeFailed(token, BudgetFailure.UNEXPECTED, BudgetsMessage.SaveFailed)
            } catch (_: IllegalStateException) {
                // The budget being edited was deleted meanwhile: nothing is left to save onto.
                if (token == session) {
                    session++
                    local.update { it.copy(editor = null) }
                }
                post(BudgetsMessage.BudgetGone)
            } catch (_: IllegalArgumentException) {
                writeFailed(token, BudgetFailure.REJECTED, BudgetsMessage.SaveFailed)
            } catch (_: RuntimeException) {
                writeFailed(token, BudgetFailure.UNEXPECTED, BudgetsMessage.SaveFailed)
            }
        }
    }

    /**
     * Deletes the budget on the slip. The undo offer is queued whether or not the slip is still
     * open when the delete lands; a budget that is already gone counts as deleted, with no offer.
     */
    fun delete() {
        val editor = local.value.editor ?: return
        val id = editor.budgetId ?: return
        if (editor.isSaving) return
        val categoryId = editor.categoryId ?: return
        // What the budget held before the delete, for the undo offer: the stored limit, not the
        // slip's possibly edited input.
        val storedLimit = uiState.value.page.lines.firstOrNull { it.id == id }?.limitMinor
        local.update { state -> state.copy(editor = state.editor?.copy(isSaving = true, failure = null)) }
        val token = session
        viewModelScope.launch {
            val deleted: Boolean? = try {
                budgetRepository.delete(id)
            } catch (_: RuntimeException) {
                // Only this coroutine's own cancellation goes on up; anything else, including a
                // CancellationException from a closed database, is a failed delete.
                currentCoroutineContext().ensureActive()
                null
            }
            when (deleted) {
                null -> writeFailed(token, BudgetFailure.DELETE_FAILED, BudgetsMessage.DeleteFailed)
                else -> {
                    val offer = if (deleted && storedLimit != null) {
                        BudgetUndo(
                            key = nextKey++,
                            budget = MonthlyBudget(
                                id = id,
                                categoryId = categoryId,
                                yearMonth = editor.month.toString(),
                                currencyCode = editor.currencyCode,
                                limitMinor = storedLimit,
                            ),
                            categoryName = editor.categoryName.orEmpty(),
                        )
                    } else {
                        null
                    }
                    val closes = token == session
                    if (closes) session++
                    local.update {
                        it.copy(
                            editor = if (closes) null else it.editor,
                            undoQueue = if (offer != null) it.undoQueue + offer else it.undoQueue,
                        )
                    }
                }
            }
        }
    }

    // endregion

    // region undo and messages

    /**
     * Writes the budget of offer [key] back with its original id. If its category was archived or
     * a newer budget took its category, month and currency, a message says the restore failed;
     * the newer budget is never overwritten.
     */
    fun undoDelete(key: Long) {
        var offer: BudgetUndo? = null
        local.update { state ->
            offer = state.undoQueue.firstOrNull { it.key == key }
            state.copy(undoQueue = state.undoQueue.filterNot { it.key == key })
        }
        val taken = offer ?: return
        viewModelScope.launch {
            try {
                budgetRepository.restoreDeleted(taken.budget)
            } catch (_: RuntimeException) {
                currentCoroutineContext().ensureActive()
                post(BudgetsMessage.RestoreFailed)
            }
        }
    }

    /** The undo offer [key] timed out or was swiped away; its budget stays deleted. */
    fun dismissUndo(key: Long) = local.update { state ->
        state.copy(undoQueue = state.undoQueue.filterNot { it.key == key })
    }

    /** The message [key] has been shown. */
    fun consumeMessage(key: Long) = local.update { state ->
        state.copy(messages = state.messages.filterNot { it.key == key })
    }

    // endregion

    private fun post(message: BudgetsMessage) {
        val queued = QueuedBudgetMessage(nextKey++, message)
        local.update { it.copy(messages = it.messages + queued) }
    }

    /** A failed write for slip [token]: on the slip if it is still open, otherwise a message. */
    private fun writeFailed(token: Long, failure: BudgetFailure, message: BudgetsMessage) {
        if (token == session) {
            local.update { state -> state.copy(editor = state.editor?.copy(isSaving = false, failure = failure)) }
        } else {
            post(message)
        }
    }

    /** Any edit clears the last write's verdict; the person is fixing it. */
    private inline fun editEditor(crossinline change: (BudgetEditorState) -> BudgetEditorState) {
        local.update { state -> state.copy(editor = state.editor?.let { change(it).copy(failure = null) }) }
    }

    companion object {
        /**
         * The currency the page opens on: the settings' default currency if an active account
         * holds it, otherwise the currency most active accounts use (the oldest account's on a
         * tie). `null` when there are no active accounts.
         */
        internal fun defaultCurrency(active: List<Account>, preferred: String): String? =
            defaultPageCurrency(active, preferred)

        /**
         * Joins budgets, the month's expenses and the categories into the page, for
         * [currencyCode] only. Totals are added with overflow checks: a total past a `Long`
         * throws instead of wrapping. Shared with the screenshot fixtures, so they show computed rows.
         */
        internal fun buildPage(
            hasAccounts: Boolean,
            canCreateBudget: Boolean,
            month: YearMonth,
            currentMonth: YearMonth,
            currencies: List<String>,
            currencyCode: String?,
            budgets: List<BudgetWithSpent>,
            expenses: List<CategoryExpense>,
            categories: List<Category>,
            previousBudgets: List<MonthlyBudget> = emptyList(),
        ): BudgetsPage {
            if (currencyCode == null) {
                return BudgetsPage(
                    hasAccounts = hasAccounts,
                    canCreateBudget = canCreateBudget,
                    month = month,
                    currentMonth = currentMonth,
                    currencies = currencies,
                )
            }
            val categoryById = categories.associateBy { it.id }
            val lines = budgets
                .filter { it.budget.currencyCode == currencyCode }
                .mapNotNull { item ->
                    val category = categoryById[item.budget.categoryId] ?: return@mapNotNull null
                    val progress = BudgetProgressCalculator.calculate(item.spentMinor, item.budget.limitMinor)
                    BudgetLine(
                        id = item.budget.id,
                        categoryId = category.id,
                        categoryName = category.name,
                        categoryIconKey = category.iconKey,
                        isCategoryArchived = category.isArchived,
                        spentMinor = progress.spentMinor,
                        limitMinor = progress.limitMinor,
                        remainingMinor = progress.remainingMinor,
                        isOverBudget = progress.isOverBudget,
                    )
                }
            val budgetedIds = lines.map { it.categoryId }.toSet()
            var totalSpent = 0L
            var unbudgetedSpent = 0L
            expenses.forEach { expense ->
                totalSpent = Math.addExact(totalSpent, expense.totalMinor)
                if (expense.categoryId !in budgetedIds) {
                    unbudgetedSpent = Math.addExact(unbudgetedSpent, expense.totalMinor)
                }
            }
            var budgeted = 0L
            var budgetedSpent = 0L
            lines.forEach { line ->
                budgeted = Math.addExact(budgeted, line.limitMinor)
                budgetedSpent = Math.addExact(budgetedSpent, line.spentMinor)
            }
            val copyable = previousBudgets.count { previous ->
                val category = categoryById[previous.categoryId]
                previous.currencyCode == currencyCode &&
                    category != null && !category.isArchived && category.type == CategoryType.EXPENSE &&
                    previous.categoryId !in budgetedIds
            }
            return BudgetsPage(
                hasAccounts = hasAccounts,
                canCreateBudget = canCreateBudget,
                month = month,
                currentMonth = currentMonth,
                currencies = currencies,
                currencyCode = currencyCode,
                lines = lines,
                openCategories = categories
                    .filter { it.type == CategoryType.EXPENSE && !it.isArchived && it.id !in budgetedIds }
                    .map { BudgetCategoryOption(it.id, it.name, it.iconKey) },
                totalSpentMinor = totalSpent,
                totalBudgetedMinor = budgeted,
                budgetedSpentMinor = budgetedSpent,
                unbudgetedSpentMinor = unbudgetedSpent,
                copyableFromPreviousMonth = copyable,
            )
        }
    }
}
