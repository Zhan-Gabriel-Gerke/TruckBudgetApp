package com.truckbudget.app.ui.spending

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.ledger.DaySection
import com.truckbudget.app.ui.ledger.EntryUndo
import com.truckbudget.app.ui.ledger.LedgerNotices
import com.truckbudget.app.ui.ledger.LedgerViewModel
import com.truckbudget.app.ui.ledger.QueuedMessage
import com.truckbudget.app.ui.ledger.restoreUndoneEntry
import com.truckbudget.app.ui.navigation.CategoryTransactionsRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One category's expenses over one period, in one currency: the drill-down page. */
data class CategoryTransactionsPage(
    val categoryId: Long,
    /** `null` when the category no longer exists. */
    val categoryName: String?,
    val categoryIconKey: String?,
    val isCategoryArchived: Boolean,
    val currencyCode: String,
    val period: DatePeriod,
    /** Every expense of the category in the period and currency, in minor units. */
    val totalMinor: Long,
    val entryCount: Int,
    /** The entries ruled by day, newest first. */
    val days: List<DaySection>,
    /** The year of today, so day heads can leave it out. */
    val currentYear: Int,
    val isError: Boolean = false,
)

data class CategoryTransactionsUiState(
    val isLoading: Boolean = true,
    /** `null` when the route could not be read: the page then says so instead of guessing. */
    val page: CategoryTransactionsPage? = null,
    /** The oldest deleted entry that can still be written back. */
    val undo: EntryUndo? = null,
    /** The oldest ledger message not yet shown. */
    val message: QueuedMessage? = null,
)

/**
 * The expenses behind one line of the spending page. Reads the same filter the line was added
 * up with (category, currency, period bounds, expenses only), so the entries always add up to
 * the line's total. All time has open bounds. Live: an entry edited or deleted here, or
 * anywhere, updates the page.
 */
@HiltViewModel
class CategoryTransactionsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    categoryRepository: CategoryRepository,
    private val transactionRepository: TransactionRepository,
    localDays: LocalDays,
    private val notices: LedgerNotices,
) : ViewModel() {

    private val route: CategoryTransactionsRoute? =
        runCatching { savedStateHandle.toRoute<CategoryTransactionsRoute>() }.getOrNull()

    private val period: DatePeriod? = route?.let { r ->
        val kind = PeriodKind.entries.firstOrNull { it.name == r.periodKind } ?: return@let null
        DatePeriod.fromBounds(kind, r.startEpochDay, r.endEpochDay)
    }

    private val page: Flow<CategoryTransactionsPage?> = run {
        val route = route
        val period = period
        if (route == null || period == null) return@run flowOf(null)
        val errorPage = CategoryTransactionsPage(
            categoryId = route.categoryId,
            categoryName = null,
            categoryIconKey = null,
            isCategoryArchived = false,
            currencyCode = route.currencyCode,
            period = period,
            totalMinor = 0L,
            entryCount = 0,
            days = emptyList(),
            currentYear = 0,
            isError = true,
        )
        combine(
            transactionRepository.observeCategoryExpenses(
                categoryId = route.categoryId,
                currencyCode = route.currencyCode,
                startEpochDay = period.startEpochDay,
                endEpochDay = period.endEpochDay,
            ),
            categoryRepository.observeAll(),
            localDays.today(),
        ) { feed, categories, today ->
            val category = categories.firstOrNull { it.id == route.categoryId }
            var total = 0L
            try {
                feed.forEach { total = Math.addExact(total, it.transaction.amountMinor) }
            } catch (_: ArithmeticException) {
                // Too large to add up exactly: this emission is an error page, the next change is read.
                return@combine errorPage
            }
            CategoryTransactionsPage(
                categoryId = route.categoryId,
                categoryName = category?.name,
                categoryIconKey = category?.iconKey,
                isCategoryArchived = category?.isArchived == true,
                currencyCode = route.currencyCode,
                period = period,
                totalMinor = total,
                entryCount = feed.size,
                // Every row is on an account in the route's currency: the query filtered on it.
                days = LedgerViewModel.buildDays(
                    feed = feed,
                    currencyById = feed.associate { it.transaction.accountId to route.currencyCode },
                    today = today,
                ),
                currentYear = today.year,
            )
        }.catch { error ->
            // A failed read: the page is left by Back, and a fresh visit reads again.
            if (error is CancellationException) throw error
            emit(errorPage)
        }
    }

    val uiState: StateFlow<CategoryTransactionsUiState> = combine(
        page,
        notices.undos,
        notices.messages,
    ) { page, undos, messages ->
        CategoryTransactionsUiState(
            isLoading = false,
            page = page,
            undo = undos.firstOrNull(),
            message = messages.firstOrNull(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CategoryTransactionsUiState(),
    )

    fun undoDelete(key: Long) {
        viewModelScope.launch { restoreUndoneEntry(notices, transactionRepository, key) }
    }

    fun dismissUndo(key: Long) = notices.dismissUndo(key)

    fun consumeMessage(key: Long) = notices.consumeMessage(key)
}
