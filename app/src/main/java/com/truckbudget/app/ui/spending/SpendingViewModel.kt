package com.truckbudget.app.ui.spending

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.truckbudget.app.data.backup.CsvExporter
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
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

/** How a CSV export ended, to be said once. */
sealed interface SpendingExportResult {
    data class Written(val entryCount: Int) : SpendingExportResult

    data object Failed : SpendingExportResult
}

data class SpendingUiState(
    val isLoading: Boolean = true,
    val page: SpendingPage? = null,
    /** The last export's outcome until the page has said it. */
    val exportResult: SpendingExportResult? = null,
)

/**
 * The period and currency an export was asked for. Kept while the file picker is open, which may
 * outlast the process, so that the file holds what was on the page when it was asked for.
 */
@Serializable
private data class ExportRequest(
    val periodKind: PeriodKind,
    val startEpochDay: Long?,
    val endEpochDay: Long?,
    val currencyCode: String,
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

/** [Selection] as plain values, saved with the page so that it outlives the process. */
@Serializable
private data class SavedSelection(
    val kind: PeriodKind,
    val anchorEpochDay: Long?,
    val customStartEpochDay: Long?,
    val customEndEpochDay: Long?,
    val currencyCode: String?,
    val handoffMonth: String?,
)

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
    private val savedStateHandle: SavedStateHandle,
    accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    userPreferencesRepository: UserPreferencesRepository,
    localDays: LocalDays,
    private val csvExporter: CsvExporter,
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
        viewModelScope.launch {
            selection.collect { savedStateHandle[SELECTION_KEY] = encodeSelection(it) }
        }
    }

    private val exportResult = MutableStateFlow<SpendingExportResult?>(null)

    val uiState: StateFlow<SpendingUiState> = combine(
        context.flatMapLatest { ctx -> pageFor(ctx) },
        exportResult,
    ) { page, result -> SpendingUiState(isLoading = false, page = page, exportResult = result) }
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
        val page = uiState.value.page
        selection.update { current ->
            val custom = current.custom
            if (page == null || current.kind != PeriodKind.CUSTOM || kind == PeriodKind.CUSTOM || custom == null) {
                return@update current.copy(kind = kind)
            }
            // Leaving a range: stay around its dates, on today if the range holds it.
            val day = if (custom.contains(page.today)) page.today else custom.end
            val target = DatePeriod.containing(kind, day, page.firstDayOfWeek)
            current.copy(kind = kind, anchor = day.takeUnless { target.contains(page.today) }, handoffMonth = null)
        }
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

    // region CSV export

    /**
     * Notes the period and currency on the page for the file about to be picked.
     *
     * @return The file name to suggest, or `null` when there is nothing to export from.
     */
    fun requestExport(): String? {
        val page = uiState.value.page ?: return null
        val currency = page.currencyCode ?: return null
        val request = ExportRequest(
            periodKind = page.period.kind,
            startEpochDay = page.period.startEpochDay,
            endEpochDay = page.period.endEpochDay,
            currencyCode = currency,
        )
        savedStateHandle[EXPORT_KEY] = Json.encodeToString(request)
        exportResult.value = null
        return csvExporter.suggestedFileName(page.period, currency)
    }

    /**
     * Writes what [requestExport] noted into the picked document. Leaving the page does not
     * cancel it, so the file is never left half written.
     */
    fun exportTo(contentResolver: ContentResolver, uri: Uri) {
        val request = savedStateHandle.get<String>(EXPORT_KEY)?.let { Json.decodeFromString<ExportRequest>(it) }
        val period = request?.let { DatePeriod.fromBounds(it.periodKind, it.startEpochDay, it.endEpochDay) }
        if (request == null || period == null) {
            exportResult.value = SpendingExportResult.Failed
            return
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                exportResult.value = try {
                    val locale = Locale.getDefault(Locale.Category.FORMAT)
                    SpendingExportResult.Written(
                        csvExporter.export(period, request.currencyCode, locale, contentResolver, uri),
                    )
                } catch (_: Exception) {
                    SpendingExportResult.Failed
                }
            }
        }
    }

    /** No app on the device can pick a place for the file. */
    fun onExportPickerMissing() {
        exportResult.value = SpendingExportResult.Failed
    }

    fun consumeExportResult() {
        exportResult.value = null
    }

    // endregion

    private companion object {
        const val EXPORT_KEY = "spending_export"

        const val SELECTION_KEY = "spending_selection"

        fun encodeSelection(selection: Selection): String = Json.encodeToString(
            SavedSelection(
                kind = selection.kind,
                anchorEpochDay = selection.anchor?.toEpochDay(),
                customStartEpochDay = selection.custom?.startEpochDay,
                customEndEpochDay = selection.custom?.endEpochDay,
                currencyCode = selection.currencyCode,
                handoffMonth = selection.handoffMonth?.toString(),
            ),
        )

        /** `null` for a selection saved by another build that cannot be read. */
        fun decodeSelection(saved: String): Selection? = try {
            val values = Json.decodeFromString<SavedSelection>(saved)
            Selection(
                kind = values.kind,
                anchor = values.anchorEpochDay?.let(LocalDate::ofEpochDay),
                custom = DatePeriod.fromBounds(
                    PeriodKind.CUSTOM,
                    values.customStartEpochDay,
                    values.customEndEpochDay,
                ) as? DatePeriod.Custom,
                currencyCode = values.currencyCode,
                handoffMonth = values.handoffMonth?.let(YearMonth::parse),
            )
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: DateTimeException) {
            null
        }

        /**
         * What was last chosen on this page, or the hand-off from Budgets: that month and
         * currency, when the route carries them.
         */
        fun initialSelection(savedStateHandle: SavedStateHandle): Selection {
            savedStateHandle.get<String>(SELECTION_KEY)?.let(::decodeSelection)?.let { return it }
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
