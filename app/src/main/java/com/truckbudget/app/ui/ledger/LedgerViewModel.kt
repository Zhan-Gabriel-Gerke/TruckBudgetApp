package com.truckbudget.app.ui.ledger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

data class LedgerUiState(
    val isLoading: Boolean = true,
    val accounts: List<HeadAccount> = emptyList(),
    val days: List<DaySection> = emptyList(),
    /** The year of "today", so day heads can leave the year out when it is the current one. */
    val currentYear: Int = 0,
) {
    val hasAccounts: Boolean get() = accounts.isNotEmpty()
    val hasEntries: Boolean get() = days.isNotEmpty()
}

/** The home ledger: the head of account balances and the entries ruled by day. */
@HiltViewModel
class LedgerViewModel @Inject constructor(
    accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val clock: Clock,
) : ViewModel() {

    val uiState: StateFlow<LedgerUiState> = combine(
        accountRepository.observeActiveWithBalance(),
        accountRepository.observeAll(),
        transactionRepository.observeFeed(),
    ) { active, all, feed -> buildState(active, all, feed, LocalDate.now(clock)) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LedgerUiState(),
        )

    /**
     * Writes a deleted entry back. It keeps its original `created_at_utc`, so it returns to its
     * place in the day. If an account it uses has been archived since, the repository refuses
     * and the entry stays deleted.
     */
    fun undoDelete(transaction: Transaction) {
        viewModelScope.launch {
            try {
                transactionRepository.insert(transaction.copy(id = 0))
            } catch (_: IllegalArgumentException) {
                // InvalidTransactionException is an IllegalArgumentException.
            }
        }
    }

    companion object {
        internal fun buildState(
            active: List<AccountWithBalance>,
            all: List<Account>,
            feed: List<TransactionWithDetails>,
            today: LocalDate,
        ): LedgerUiState {
            val currencyById = all.associate { it.id to it.currencyCode }
            val todayEpochDay = today.toEpochDay()
            val days = feed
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
                currentYear = today.year,
            )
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
