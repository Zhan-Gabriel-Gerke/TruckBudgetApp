package com.truckbudget.app.ui.ledger

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.data.db.entity.RecurringRuleWithDetails
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.InvalidTransactionException
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.repo.toDomain
import com.truckbudget.app.data.repo.toEntity
import com.truckbudget.app.di.DefaultDispatcher
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.LedgerFilter
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.LedgerMatcher
import com.truckbudget.app.domain.service.MoneyParser
import com.truckbudget.app.domain.service.RecurrenceSchedule
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.transaction.AccountOption
import com.truckbudget.app.ui.transaction.CategoryOption
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One column of the ledger head. */
data class HeadAccount(
    val id: Long,
    val name: String,
    val type: AccountType,
    val currencyCode: String,
    val balanceMinor: Long,
)

/** An amount in one currency; the sign is the direction. */
data class CurrencyAmount(val currencyCode: String, val minor: Long)

/** One ruled entry line. */
data class EntryRow(
    val id: Long,
    val type: TransactionType,
    /** The category name; `null` for a transfer. */
    val categoryName: String?,
    val categoryIconKey: String?,
    val accountName: String,
    /** The account a transfer went to; `null` otherwise. */
    val targetAccountName: String?,
    val note: String?,
    /** Always positive; [type] gives the direction. */
    val amountMinor: Long,
    val currencyCode: String,
    /** For a transfer between currencies: what the target received, in [targetCurrencyCode]. */
    val targetAmountMinor: Long?,
    val targetCurrencyCode: String?,
) {
    val isCrossCurrencyTransfer: Boolean
        get() = type == TransactionType.TRANSFER && targetCurrencyCode != null &&
            targetCurrencyCode != currencyCode
}

enum class RelativeDay { TODAY, YESTERDAY, OTHER }

/** A day's block of entries, with the day's net per currency for the right column. */
data class DaySection(
    val epochDay: Long,
    val relativeDay: RelativeDay,
    /** Income minus expense per currency, non-zero only, in order of first appearance. */
    val nets: List<CurrencyAmount>,
    val entries: List<EntryRow>,
)

/**
 * A repeating entry: what it writes, how often, and its oldest date not yet written in or
 * skipped. [entry] carries the rule's id, not a ledger entry's.
 */
data class RecurringRow(
    val entry: EntryRow,
    val frequency: RepeatFrequency,
    val nextEpochDay: Long,
    /** How many of its dates have come and wait, [nextEpochDay] included; 0 if it is not due. */
    val datesWaiting: Int = 0,
) {
    val id: Long get() = entry.id
}

/**
 * What the person has typed and ticked in the ledger search; [filter] is what it asks for. It is
 * saved with the page, so it holds only plain values.
 */
@Serializable
data class LedgerSearchForm(
    val query: String = "",
    val types: Set<TransactionType> = emptySet(),
    val accountIds: Set<Long> = emptySet(),
    val categoryIds: Set<Long> = emptySet(),
    /** The chosen dates, both ends included; set together or not at all. */
    val startEpochDay: Long? = null,
    val endEpochDay: Long? = null,
    val minInput: String = "",
    val maxInput: String = "",
) {
    val dates: DatePeriod.Custom?
        get() = DatePeriod.fromBounds(PeriodKind.CUSTOM, startEpochDay, endEpochDay) as? DatePeriod.Custom

    private val min get() = MoneyParser.parseBound(minInput)
    private val max get() = MoneyParser.parseBound(maxInput)

    /** An amount that cannot be read asks for nothing; the field says so. */
    val isMinInvalid: Boolean get() = minInput.isNotBlank() && min == null
    val isMaxInvalid: Boolean get() = maxInput.isNotBlank() && max == null

    /** How many kinds of filter are set, the words aside. */
    val filterCount: Int
        get() = listOf(
            types.isNotEmpty(),
            accountIds.isNotEmpty(),
            categoryIds.isNotEmpty(),
            dates != null,
            min != null || max != null,
        ).count { it }

    val isBlank: Boolean get() = this == LedgerSearchForm()

    /** The two amounts may be written in either order. */
    val filter: LedgerFilter
        get() {
            val low = min
            val high = max
            val swap = low != null && high != null && low > high
            return LedgerFilter(
                query = query,
                types = types,
                accountIds = accountIds,
                categoryIds = categoryIds,
                dates = dates,
                minAmount = if (swap) high else low,
                maxAmount = if (swap) low else high,
            )
        }
}

/**
 * An open ledger search. [accounts] and [categories] are those the entries use, archived ones
 * included, so every choice can find something.
 */
data class LedgerSearch(
    val form: LedgerSearchForm = LedgerSearchForm(),
    val accounts: List<AccountOption> = emptyList(),
    val categories: List<CategoryOption> = emptyList(),
    val resultCount: Int = 0,
)

data class LedgerUiState(
    val isLoading: Boolean = true,
    val accounts: List<HeadAccount> = emptyList(),
    /** Every entry, or only those found while [search] is open. */
    val days: List<DaySection> = emptyList(),
    /** Repeating entries whose next date has come, oldest first. Empty while searching. */
    val due: List<RecurringRow> = emptyList(),
    /** Every repeating entry, the soonest first. */
    val repeating: List<RecurringRow> = emptyList(),
    /** The open search, or `null` on the plain ledger. */
    val search: LedgerSearch? = null,
    /** The year of "today", so day heads can leave the year out when it is the current one. */
    val currentYear: Int = 0,
    /**
     * The oldest struck-out entry that can still be written back. Offers queue in
     * [LedgerNotices], not in the screen, so they survive a trip to another tab; the screen
     * shows one at a time until each is taken or let go.
     */
    val undo: EntryUndo? = null,
    /** How many offers wait behind [undo]. */
    val queuedUndos: Int = 0,
    /** The due entry just written in or skipped, while it can be taken back. */
    val dueUndo: DueUndo? = null,
    /** The oldest message not yet shown. */
    val message: QueuedMessage? = null,
) {
    val hasAccounts: Boolean get() = accounts.isNotEmpty()
    val hasEntries: Boolean get() = days.isNotEmpty()
}

/** The home ledger: the head of account balances and the entries ruled by day. */
@HiltViewModel
class LedgerViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val recurringRepository: RecurringRepository,
    localDays: LocalDays,
    private val notices: LedgerNotices,
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    /** The search form while the search is open, else `null`. It outlives the process. */
    private val searchForm = savedStateHandle.getStateFlow<String?>(SEARCH_KEY, null).map { it?.let(::decodeSearch) }

    private val local = combine(
        notices.undos,
        notices.messages,
        searchForm,
        recurringRepository.observeAll(),
        notices.dueUndo,
    ) { undos, messages, search, rules, dueUndo -> Local(undos, messages.firstOrNull(), search, rules, dueUndo) }

    val uiState: StateFlow<LedgerUiState> = combine(
        accountRepository.observeActiveWithBalance(),
        accountRepository.observeAll(),
        transactionRepository.observeFeed(),
        localDays.today(),
        local,
    ) { active, all, feed, today, local ->
        buildState(active, all, feed, today, local.search, local.rules).copy(
            undo = local.undos.firstOrNull(),
            queuedUndos = (local.undos.size - 1).coerceAtLeast(0),
            dueUndo = local.dueUndo,
            message = local.message,
        )
    }
        // A long ledger is regrouped, and searched at every letter typed: not on the main thread.
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LedgerUiState(),
        )

    fun openSearch() {
        if (savedSearch() == null) saveSearch(LedgerSearchForm())
    }

    /** Back to the whole ledger; the search is forgotten. */
    fun closeSearch() {
        saveSearch(null)
    }

    /** Applies [change] to the open search as it is now, so quick edits never undo each other. */
    fun updateSearch(change: (LedgerSearchForm) -> LedgerSearchForm) {
        savedSearch()?.let { saveSearch(change(it)) }
    }

    private fun savedSearch(): LedgerSearchForm? = savedStateHandle.get<String>(SEARCH_KEY)?.let(::decodeSearch)

    private fun saveSearch(form: LedgerSearchForm?) {
        savedStateHandle[SEARCH_KEY] = form?.let(Json::encodeToString)
    }

    /** The undo offer [key] timed out or was swiped away; its entry stays deleted. */
    fun dismissUndo(key: Long) = notices.dismissUndo(key)

    /**
     * Writes the entry of offer [key] back with [TransactionRepository.restoreDeleted]: same id,
     * same `created_at_utc`, so it returns to its place in the day, and archived references it
     * already had still pass. If it is refused, the entry stays deleted and a message says why.
     */
    fun undoDelete(key: Long) {
        viewModelScope.launch { restoreUndoneEntry(notices, transactionRepository, key) }
    }

    fun consumeMessage(key: Long) = notices.consumeMessage(key)

    /**
     * Writes the entry of repeating entry [ruleId] due on [dueEpochDay] into the ledger. If it is
     * refused, it stays due and a message says why. Otherwise it can be taken back for a while.
     */
    fun writeDue(ruleId: Long, dueEpochDay: Long) {
        val row = repeatingRow(ruleId)
        changeRule(
            onFailure = { LedgerMessage.WriteInFailed((it as? InvalidTransactionException)?.reason) },
        ) {
            recurringRepository.writeDue(ruleId, dueEpochDay)?.let { offerDueUndo(ruleId, dueEpochDay, it, row) }
        }
    }

    /**
     * Lets the date [dueEpochDay] of repeating entry [ruleId] pass without an entry. It can be
     * taken back for a while.
     */
    fun skipDue(ruleId: Long, dueEpochDay: Long) {
        val row = repeatingRow(ruleId)
        changeRule {
            if (recurringRepository.skipDue(ruleId, dueEpochDay)) offerDueUndo(ruleId, dueEpochDay, null, row)
        }
    }

    private fun repeatingRow(ruleId: Long): EntryRow? = uiState.value.repeating.firstOrNull { it.id == ruleId }?.entry

    private fun offerDueUndo(ruleId: Long, dueEpochDay: Long, written: Transaction?, row: EntryRow?) =
        notices.offerDueUndo(ruleId, dueEpochDay, written, row?.categoryName, row?.targetAccountName)

    /** Takes back what offer [key] is about: its date is due again, and an entry it wrote is gone. */
    fun undoDue(key: Long) = changeRule {
        val offer = notices.takeDueUndo(key) ?: return@changeRule
        if (recurringRepository.undoDue(offer.ruleId, offer.dueEpochDay, offer.written)) {
            // Were it deleted and then brought back, it would be in the ledger and due as well.
            offer.written?.let { notices.dropUndoOfEntry(it.id) }
        } else {
            notices.post(LedgerMessage.RepeatChangeFailed)
        }
    }

    /** The offer [key] timed out or was swiped away. */
    fun dismissDueUndo(key: Long) {
        notices.takeDueUndo(key)
    }

    /** Ends repeating entry [ruleId]; the entries already written stay. */
    fun stopRepeating(ruleId: Long) = changeRule {
        recurringRepository.stop(ruleId)
        notices.dropDueUndo(ruleId)
    }

    /** Runs [change] to its end even if the page is left, and posts what went wrong, if anything. */
    private fun changeRule(
        onFailure: (RuntimeException) -> LedgerMessage = { LedgerMessage.RepeatChangeFailed },
        change: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                try {
                    change()
                } catch (error: RuntimeException) {
                    notices.post(onFailure(error))
                }
            }
        }
    }

    private data class Local(
        val undos: List<EntryUndo>,
        val message: QueuedMessage?,
        val search: LedgerSearchForm?,
        val rules: List<RecurringRuleWithDetails>,
        val dueUndo: DueUndo?,
    )

    companion object {
        private const val SEARCH_KEY = "ledger_search"

        /** A search saved by another build that cannot be read opens blank. */
        private fun decodeSearch(saved: String): LedgerSearchForm = try {
            Json.decodeFromString(saved)
        } catch (_: IllegalArgumentException) {
            LedgerSearchForm()
        }

        internal fun buildState(
            active: List<AccountWithBalance>,
            all: List<Account>,
            feed: List<TransactionWithDetails>,
            today: LocalDate,
            searchForm: LedgerSearchForm? = null,
            rules: List<RecurringRuleWithDetails> = emptyList(),
        ): LedgerUiState {
            val currencyById = all.associate { it.id to it.currencyCode }
            val repeating = rules.mapNotNull { it.toRow(currencyById, today) }
            val accountOptions = if (searchForm == null) emptyList() else accountOptions(feed, all)
            val categoryOptions = if (searchForm == null) emptyList() else categoryOptions(feed)
            // A choice whose last entry has gone is no longer offered, so it must not go on
            // hiding entries; it counts again if the entry comes back (an undo).
            val form = searchForm?.copy(
                accountIds = searchForm.accountIds intersect accountOptions.map { it.id }.toSet(),
                categoryIds = searchForm.categoryIds intersect categoryOptions.map { it.id }.toSet(),
            )
            val shown = if (form == null) feed else search(feed, currencyById, form.filter)
            val days = buildDays(shown, currencyById, today)
            return LedgerUiState(
                isLoading = false,
                accounts = active.map {
                    HeadAccount(
                        id = it.account.id,
                        name = it.account.name,
                        type = it.account.type,
                        currencyCode = it.account.currencyCode,
                        balanceMinor = it.currentBalanceMinor,
                    )
                },
                days = days,
                due = if (form == null) repeating.filter { it.datesWaiting > 0 } else emptyList(),
                repeating = repeating,
                search = form?.let {
                    LedgerSearch(
                        form = it,
                        accounts = accountOptions,
                        categories = categoryOptions,
                        resultCount = days.sumOf { it.entries.size },
                    )
                },
                currentYear = today.year,
            )
        }

        private fun search(
            feed: List<TransactionWithDetails>,
            currencyById: Map<Long, String>,
            filter: LedgerFilter,
        ): List<TransactionWithDetails> {
            val matcher = LedgerMatcher(filter)
            return feed.filter { item ->
                val entry = item.transaction
                val currency = currencyById[entry.accountId] ?: return@filter false
                matcher.matches(
                    entry = entry.toDomain(),
                    texts = listOf(entry.note, item.categoryName, item.accountName, item.targetAccountName),
                    currencyCode = currency,
                    targetCurrencyCode = entry.targetAccountId?.let(currencyById::get),
                )
            }
        }

        private fun accountOptions(feed: List<TransactionWithDetails>, all: List<Account>): List<AccountOption> {
            val used = feed.flatMapTo(HashSet()) { listOfNotNull(it.transaction.accountId, it.transaction.targetAccountId) }
            return all.filter { it.id in used }.map { AccountOption(it.id, it.name, it.currencyCode) }
        }

        private fun categoryOptions(feed: List<TransactionWithDetails>): List<CategoryOption> = feed
            .distinctBy { it.transaction.categoryId }
            .mapNotNull { item ->
                item.transaction.categoryId?.let { id ->
                    CategoryOption(id, item.categoryName.orEmpty(), item.categoryIconKey.orEmpty())
                }
            }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))

        /**
         * [feed] (in feed order) as ruled day sections: each day's entries with its net per
         * currency, and whether it is today or yesterday. Entries whose account currency is not
         * in [currencyById] are left out.
         */
        internal fun buildDays(
            feed: List<TransactionWithDetails>,
            currencyById: Map<Long, String>,
            today: LocalDate,
        ): List<DaySection> {
            val todayEpochDay = today.toEpochDay()
            return feed
                .groupBy { it.transaction.dateEpochDay }
                .map { (epochDay, items) ->
                    val rows = items.mapNotNull { it.toRow(currencyById) }
                    DaySection(
                        epochDay = epochDay,
                        relativeDay = when (epochDay) {
                            todayEpochDay -> RelativeDay.TODAY
                            todayEpochDay - 1 -> RelativeDay.YESTERDAY
                            else -> RelativeDay.OTHER
                        },
                        nets = dayNets(rows),
                        entries = rows,
                    )
                }
                .filter { it.entries.isNotEmpty() }
        }

        private fun TransactionWithDetails.toRow(currencyById: Map<Long, String>): EntryRow? {
            val t = transaction
            val currency = currencyById[t.accountId] ?: return null
            val targetCurrency = t.targetAccountId?.let(currencyById::get)
            return EntryRow(
                id = t.id,
                type = t.type,
                categoryName = categoryName,
                categoryIconKey = categoryIconKey,
                accountName = accountName,
                targetAccountName = targetAccountName,
                note = t.note,
                amountMinor = t.amountMinor,
                currencyCode = currency,
                targetAmountMinor = if (targetCurrency != null && targetCurrency != currency) {
                    t.targetAmountMinor ?: t.amountMinor
                } else {
                    null
                },
                targetCurrencyCode = targetCurrency,
            )
        }

        /** The rule as the entry it writes next, in the same words as the ledger's own rows. */
        private fun RecurringRuleWithDetails.toRow(currencyById: Map<Long, String>, today: LocalDate): RecurringRow? {
            val entry = TransactionWithDetails(
                transaction = rule.toDomain().dueEntry().toEntity().copy(id = rule.id),
                accountName = accountName,
                targetAccountName = targetAccountName,
                categoryName = categoryName,
                categoryIconKey = categoryIconKey,
                categoryColorHex = null,
            ).toRow(currencyById) ?: return null
            return RecurringRow(
                entry = entry,
                frequency = rule.frequency,
                nextEpochDay = rule.nextEpochDay,
                datesWaiting = RecurrenceSchedule.datesWaiting(
                    rule.frequency,
                    rule.anchorEpochDay,
                    rule.nextEpochDay,
                    today.toEpochDay(),
                ),
            )
        }

        /**
         * Income minus expense per currency. Transfers move money between the person's own
         * accounts, so they add nothing to a day's net, in one currency or across two.
         */
        private fun dayNets(rows: List<EntryRow>): List<CurrencyAmount> {
            val nets = LinkedHashMap<String, Long>()
            rows.forEach { row ->
                val signed = when (row.type) {
                    TransactionType.INCOME -> row.amountMinor
                    TransactionType.EXPENSE -> -row.amountMinor
                    TransactionType.TRANSFER -> return@forEach
                }
                nets[row.currencyCode] = (nets[row.currencyCode] ?: 0L) + signed
            }
            return nets.filterValues { it != 0L }.map { (code, minor) -> CurrencyAmount(code, minor) }
        }
    }
}
