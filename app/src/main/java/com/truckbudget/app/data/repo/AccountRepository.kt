package com.truckbudget.app.data.repo

import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.service.CurrencyScale
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Accounts. They are archived, never deleted. */
@Singleton
class AccountRepository @Inject constructor(
    private val database: AppDatabase,
    private val clock: Clock,
) {
    private val accountDao = database.accountDao()
    private val transactionDao = database.transactionDao()
    private val recurringRuleDao = database.recurringRuleDao()

    /** Active accounts with their live balance, oldest first. */
    fun observeActiveWithBalance(): Flow<List<AccountWithBalance>> =
        accountDao.observeActiveWithBalance()

    /** Every account, archived ones included, oldest first. */
    fun observeAll(): Flow<List<Account>> =
        accountDao.observeAll().map { accounts -> accounts.map { it.toDomain() } }

    suspend fun getById(id: Long): Account? = accountDao.getById(id)?.toDomain()

    /**
     * Inserts [account], which must not be saved yet (`id == 0`). `created_at_utc` is taken from
     * the clock unless the account carries a non-zero value.
     *
     * @return The id of the new account.
     * @throws IllegalArgumentException If the id is not 0, the name is blank or the currency is
     *   not a supported currency code.
     */
    suspend fun insert(account: Account): Long {
        require(account.id == 0L) { "A new account must have id 0, not ${account.id}" }
        validate(account)
        val createdAtUtc = if (account.createdAtUtc != 0L) account.createdAtUtc else clock.millis()
        return accountDao.insert(account.copy(createdAtUtc = createdAtUtc).toEntity())
    }

    /**
     * Overwrites the stored account with the same id, including its archived flag. The stored
     * `created_at_utc` is always kept. The currency may change only to one with the same
     * [CurrencyScale], and only while no transaction or repeating entry refers to the account (as
     * `account_id` or `target_account_id`); otherwise stored minor amounts would change meaning.
     *
     * @throws IllegalArgumentException If the name is blank, the currency is not supported, or the
     *   currency changes to one with another scale or on an account that has transactions.
     * @throws IllegalStateException If no account has this id.
     */
    suspend fun update(account: Account) {
        validate(account)
        database.withTransaction {
            val stored = checkNotNull(accountDao.getById(account.id)) {
                "Account ${account.id} does not exist"
            }
            if (account.currencyCode != stored.currencyCode) {
                require(
                    CurrencyScale.scaleOf(account.currencyCode) ==
                        CurrencyScale.scaleOf(stored.currencyCode),
                ) {
                    "Account ${account.id} cannot change from ${stored.currencyCode} to " +
                        "${account.currencyCode}: the minor-unit scales differ"
                }
                require(
                    transactionDao.countReferencingAccount(account.id) == 0 &&
                        recurringRuleDao.countReferencingAccount(account.id) == 0,
                ) {
                    "Account ${account.id} has transactions or repeats; its currency cannot change"
                }
            }
            accountDao.update(account.copy(createdAtUtc = stored.createdAtUtc).toEntity())
        }
    }

    /**
     * Archives the account; it and its history stay in the database.
     *
     * @throws IllegalStateException If no account has this id.
     */
    suspend fun archive(id: Long) {
        check(accountDao.setArchived(id, archived = true) == 1) { "Account $id does not exist" }
    }

    private fun validate(account: Account) {
        require(account.name.isNotBlank()) { "Account name must not be blank" }
        require(CurrencyCodes.isValid(account.currencyCode)) {
            "Unsupported currency code: ${account.currencyCode}"
        }
    }
}
