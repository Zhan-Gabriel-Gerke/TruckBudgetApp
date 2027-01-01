package com.truckbudget.app.ui.spending

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.domain.service.SpendingReport
import com.truckbudget.app.domain.service.SpendingReportCalculator
import com.truckbudget.app.domain.service.SpendingTrend
import com.truckbudget.app.domain.service.SpendingTrendCalculator
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.common.defaultPageCurrency
import com.truckbudget.app.ui.navigation.SpendingRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Everything the spending page shows, for one period and one currency. The period, the
 * currency, the report and the trend always come from the same query result, so the page never
 * pairs one period's label with another period's figures or budget flags.
 */
data class SpendingPage(
    /** Any account, archived included: archived history stays reportable. */
    val hasAccounts: Boolean,
    /** Currencies of all accounts, archived included, in account order. */
    val currencies: List<String>,
    /** `null` only when there are no accounts. */
    val currencyCode: String?,
    val period: DatePeriod,
    val today: LocalDate,
    val firstDayOfWeek: DayOfWeek,
    val report: SpendingReport,
    /** `null` when the period gets no trend (see [SpendingTrendCalculator]). */
    val trend: SpendingTrend?,
    /** The totals could not be read or added up (for example, they do not fit in a `Long`). */
    val isError: Boolean = false,
) {
    /** The period holds today: no "back to today" is offered. */
    val isCurrentPeriod: Boolean get() = period.contains(today)

    /** All time has no neighbours; every other period can move. */
    val canMove: Boolean get() = period.previous() != null

    /** Budgets are monthly, so over-budget flags exist only for a month. */
    val showsBudgets: Boolean get() = period is DatePeriod.Month
}

data class SpendingUiState(
    val isLoading: Boolean = true,
    val page: SpendingPage? = null,
)

/**
 * The person's choices. [anchor] is a day inside the chosen period, or `null` to follow today
 * (across midnight and month ends); [custom] is the picked range, kept while other kinds are
 * shown. [currencyCode] `null` follows the default currency.
 *
 * [handoffMonth] is the month asked for by Budgets before today is known: this month means
 * "follow today", any other month pins the page to it. [pinned] settles it once today arrives.
 */
private data class Selection(
    val kind: PeriodKind = PeriodKind.MONTH,
    val anchor: LocalDate? = null,
    val custom: DatePeriod.Custom? = null,
    val currencyCode: String? = null,
    val handoffMonth: YearMonth? = null,
) {
    /** The day the chosen period is built around, `null` to follow [today]. */
    fun anchorOn(today: LocalDate): LocalDate? =
        anchor ?: handoffMonth?.takeUnless { it == YearMonth.from(today) }?.atDay(1)

    /** The hand-off settled against [today]: the same page, now without [handoffMonth]. */
    fun pinned(today: LocalDate): Selection =
        if (handoffMonth == null) this else copy(anchor = anchorOn(today), handoffMonth = null)

    fun periodOn(today: LocalDate, firstDayOfWeek: DayOfWeek): DatePeriod =
        DatePeriod.containing(kind, anchorOn(today) ?: today, firstDayOfWeek, custom)
}

private data class PageContext(
    val hasAccounts: Boolean,
    val currencies: List<String>,
    val currencyCode: String?,
    val period: DatePeriod,
    val today: LocalDate,
    val firstDayOfWeek: DayOfWeek,
)

/**
 * The spending page: what was spent per category over a chosen period in one currency, with the
 * period's trend. Money stays in `Long` minor units and nothing is summed across currencies.
 * Aggregation lives in [SpendingReportCalculator] and [SpendingTrendCalculator]; a failed or
 * overflowing query becomes an error page, never a crash or a wrong figure.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SpendingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    userPreferencesRepository: UserPreferencesRepository,
    localDays: LocalDays,
) : ViewModel() {

    private val selection = MutableStateFlow(initialSelection(savedStateHandle))

    private val context: Flow<PageContext> = combine(
        accountRepository.observeAll(),
        userPreferencesRepository.userPreferences,
        localDays.today(),
        selection,
    ) { accounts, preferences, today, selected ->
        val active = accounts.filter { !it.isArchived }
        val currencies = accounts.map { it.currencyCode }.distinct()
        val firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        PageContext(
            hasAccounts = accounts.isNotEmpty(),
            currencies = currencies,
            currencyCode = selected.currencyCode?.takeIf { it in currencies }
                ?: defaultPageCurrency(active.ifEmpty { accounts }, preferences.defaultCurrencyCode),
            period = selected.periodOn(today, firstDayOfWeek),
            today = today,
            firstDayOfWeek = firstDayOfWeek,
        )
    }.distinctUntilChanged()

    init {
        // Settle a hand-off from Budgets on the first day read; the page already shows the
        // same period meanwhile (see Selection.anchorOn), so nothing on screen moves.
        viewModelScope.launch {
            val today = localDays.today().first()
            selection.update { it.pinned(today) }
        }
    }

    val uiState: StateFlow<SpendingUiState> = context
        .flatMapLatest { ctx -> pageFor(ctx) }
        .map { SpendingUiState(isLoading = false, page = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SpendingUiState(),
        )

    /**
     * One query per period and currency; the report, the trend and the budget flags are all
     * computed from its result. Totals too large to add up exactly make that emission an error
     * page, and the next change to the data is read as usual. A failed read ends only this
     * query: choosing another period or currency starts a fresh one.
     */
    private fun pageFor(ctx: PageContext): Flow<SpendingPage> {
        fun page(report: SpendingReport, trend: SpendingTrend?, isError: Boolean = false) = SpendingPage(
            hasAccounts = ctx.hasAccounts,
            currencies = ctx.currencies,
            currencyCode = ctx.currencyCode,
            period = ctx.period,
            today = ctx.today,
            firstDayOfWeek = ctx.firstDayOfWeek,
            report = report,
            trend = trend,
            isError = isError,
        )
        val currency = ctx.currencyCode ?: return flowOf(page(SpendingReport.EMPTY, null))
        return transactionRepository.observeDailySpending(
            currencyCode = currency,
            startEpochDay = ctx.period.startEpochDay,
            endEpochDay = ctx.period.endEpochDay,
            budgetMonth = (ctx.period as? DatePeriod.Month)?.month,
        )
            .map { rows ->
                try {
                    val report = SpendingReportCalculator.build(rows)
                    page(report, SpendingTrendCalculator.build(ctx.period, report.days, ctx.firstDayOfWeek))
                } catch (_: ArithmeticException) {
                    page(SpendingReport.EMPTY, null, isError = true)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(page(SpendingReport.EMPTY, null, isError = true))
            }
    }

    // region choices

    /** Shows [kind] around the day now shown. Custom needs a range: see [selectCustomRange]. */
    fun selectKind(kind: PeriodKind) {
        if (kind == PeriodKind.CUSTOM && selection.value.custom == null) return
        selection.update { it.copy(kind = kind) }
    }

    /** Shows the range from [start] to [end], both inclusive, in either order. */
    fun selectCustomRange(start: LocalDate, end: LocalDate) {
        val range = if (end.isBefore(start)) DatePeriod.Custom(end, start) else DatePeriod.Custom(start, end)
        selection.update { it.copy(kind = PeriodKind.CUSTOM, custom = range) }
    }

    fun previous() = move { it.previous() }

    fun next() = move { it.next() }

    /** Back to the period holding today; from then on the page follows it across midnight. */
    fun showCurrent() = selection.update { selected ->
        when (selected.kind) {
            PeriodKind.CUSTOM -> selected.custom?.let { custom ->
                // A custom range keeps its length and ends today.
                val today = uiState.value.page?.today ?: return@let selected
                selected.copy(custom = DatePeriod.Custom(today.minusDays(custom.lengthInDays - 1), today))
            } ?: selected
            else -> selected.copy(anchor = null, handoffMonth = null)
        }
    }

    fun selectCurrency(currencyCode: String) = selection.update { it.copy(currencyCode = currencyCode) }

    /**
     * Steps from the *chosen* period, not the one on screen: two quick taps move two periods
     * even when the first one's figures have not arrived yet.
     */
    private fun move(step: (DatePeriod) -> DatePeriod?) {
        // The page's own week start, so a step never moves to a week shaped unlike the one shown.
        val page = uiState.value.page ?: return
        val today = page.today
        selection.update { current ->
            val selected = current.pinned(today)
            val chosen = selected.periodOn(today, page.firstDayOfWeek)
            val target = step(chosen) ?: return@update selected
            if (target is DatePeriod.Custom) {
                selected.copy(custom = target)
            } else {
                // Landing on the period that holds today goes back to following today.
                selected.copy(anchor = target.start?.takeUnless { target.contains(today) })
            }
        }
    }

    // endregion

    private companion object {
        /** The hand-off from Budgets: that month and currency, when the route carries them. */
        fun initialSelection(savedStateHandle: SavedStateHandle): Selection {
            val route = runCatching { savedStateHandle.toRoute<SpendingRoute>() }.getOrNull()
                ?: return Selection()
            val month = route.month?.let {
                try {
                    YearMonth.parse(it)
                } catch (_: DateTimeParseException) {
                    null
                }
            }
            return Selection(
                kind = PeriodKind.MONTH,
                currencyCode = route.currencyCode,
                handoffMonth = month,
            )
        }
    }
}
