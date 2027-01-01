package com.truckbudget.app.data.repo

import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.db.entity.LedgerExportRow
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.domain.model.DailyCategorySpend
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.TransactionValidator
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.domain.service.ValidationResult
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Thrown when a transaction draft breaks one of the validation rules; [reason] says which. */
class InvalidTransactionException(
    val reason: ValidationReason,
) : IllegalArgumentException("Invalid transaction: $reason")

/** The only write path for transactions: every insert and update is validated first. */
@Singleton
class TransactionRepository @Inject constructor(
    private val database: AppDatabase,
    private val clock: Clock,
) {
    private val transactionDao = database.transactionDao()
    private val accountDao = database.accountDao()
    private val categoryDao = database.categoryDao()

    /** Every transaction with its account, target account and category details, newest first. */
    fun observeFeed(): Flow<List<TransactionWithDetails>> = transactionDao.observeFeed()

    /** Expenses per category for one currency between two epoch days, both inclusive. */
    fun observeExpensesByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<CategoryExpense>> =
        transactionDao.observeExpensesByCategory(currencyCode, startEpochDay, endEpochDay)

    /**
     * Expenses in [currencyCode] per category and day, dated between [startEpochDay] and
     * [endEpochDay] inclusive. A `null` bound is open (all time). With [budgetMonth], each row
     * carries its category's budget limit for that month and currency.
     */
    fun observeDailySpending(
        currencyCode: String,
        startEpochDay: Long?,
        endEpochDay: Long?,
        budgetMonth: YearMonth? = null,
    ): Flow<List<DailyCategorySpend>> =
        transactionDao.observeDailyExpensesByCategory(
            currencyCode = currencyCode,
            startEpochDay = startEpochDay ?: OPEN_START,
            endEpochDay = endEpochDay ?: OPEN_END,
            yearMonth = budgetMonth?.toString(),
        ).map { rows -> rows.map { it.toDomain() } }

    /**
     * The expenses of one category in [currencyCode] between [startEpochDay] and [endEpochDay]
     * inclusive, newest first. A `null` bound is open (all time).
     */
    fun observeCategoryExpenses(
        categoryId: Long,
        currencyCode: String,
        startEpochDay: Long?,
        endEpochDay: Long?,
    ): Flow<List<TransactionWithDetails>> =
        transactionDao.observeCategoryExpenses(
            categoryId = categoryId,
            currencyCode = currencyCode,
            startEpochDay = startEpochDay ?: OPEN_START,
            endEpochDay = endEpochDay ?: OPEN_END,
        )

    /**
     * Every entry with money in [currencyCode] between [startEpochDay] and [endEpochDay]
     * inclusive, oldest first. A `null` bound is open (all time).
     */
    suspend fun entriesForExport(
        currencyCode: String,
        startEpochDay: Long?,
        endEpochDay: Long?,
    ): List<LedgerExportRow> = transactionDao.entriesForExport(
        currencyCode = currencyCode,
        startEpochDay = startEpochDay ?: OPEN_START,
        endEpochDay = endEpochDay ?: OPEN_END,
    )

    suspend fun getById(id: Long): Transaction? = transactionDao.getById(id)?.toDomain()

    /**
     * Validates and inserts [draft], which must not be saved yet (`id == 0`). An archived
     * account, target account or category is rejected. `created_at_utc` is taken from the clock
     * unless the draft carries a non-zero value. A same-currency transfer whose
     * `targetAmountMinor` equals `amountMinor` is stored with `null`.
     *
     * @return The id of the new transaction.
     * @throws IllegalArgumentException If the draft's id is not 0.
     * @throws InvalidTransactionException If the draft breaks a validation rule.
     */
    suspend fun insert(draft: Transaction): Long {
        require(draft.id == 0L) { "A new transaction must have id 0, not ${draft.id}" }
        return database.withTransaction {
            val valid = validate(draft, existing = null)
            val createdAtUtc = if (valid.createdAtUtc != 0L) valid.createdAtUtc else clock.millis()
            transactionDao.insert(valid.copy(createdAtUtc = createdAtUtc).toEntity())
        }
    }

    /**
     * Validates [draft] and overwrites the stored transaction with the same id. An archived
     * reference is rejected only when it differs from the stored row's value, so an old
     * transaction on an archived account can still be edited. The stored `created_at_utc` is
     * always kept; the draft's value is ignored. A same-currency transfer whose
     * `targetAmountMinor` equals `amountMinor` is stored with `null`.
     *
     * @throws IllegalStateException If no transaction has the draft's id.
     * @throws InvalidTransactionException If the draft breaks a validation rule.
     */
    suspend fun update(draft: Transaction): Unit = database.withTransaction {
        val existing = transactionDao.getById(draft.id)
            ?: throw IllegalStateException("Transaction ${draft.id} does not exist")
        val valid = validate(draft, existing.toDomain())
        transactionDao.update(valid.copy(createdAtUtc = existing.createdAtUtc).toEntity())
    }

    /**
     * Writes a just-deleted transaction back exactly as it was: same id, same `created_at_utc`,
     * so it returns to its place in the feed. It is validated like an update against the row it
     * was, so archived references the row already had still pass; anything else that has since
     * become invalid is refused. A same-currency transfer whose `targetAmountMinor` equals
     * `amountMinor` is stored with `null`, as on every write.
     *
     * @return The restored transaction's id, which is [deleted]'s.
     * @throws IllegalArgumentException If [deleted] was never stored (`id == 0`).
     * @throws IllegalStateException If a transaction with that id exists, e.g. on a double restore.
     * @throws InvalidTransactionException If the row breaks a validation rule now.
     */
    suspend fun restoreDeleted(deleted: Transaction): Long {
        require(deleted.id != 0L) { "Only a stored transaction can be restored" }
        return database.withTransaction {
            check(transactionDao.getById(deleted.id) == null) {
                "Transaction ${deleted.id} already exists"
            }
            val valid = validate(deleted, existing = deleted)
            transactionDao.insert(valid.toEntity())
        }
    }

    /** @return `true` if a transaction was deleted. */
    suspend fun deleteById(id: Long): Boolean = transactionDao.deleteById(id) > 0

    /**
     * Loads the referenced account, target account and category, runs the validator, and
     * returns the draft to store. Must run inside the caller's database transaction.
     *
     * @param existing The stored row on update, so that unchanged archived references pass.
     * @return [draft], with `targetAmountMinor` set to `null` for a same-currency transfer whose
     *   target amount equals its amount, so such transfers are always stored the same way.
     */
    private suspend fun validate(draft: Transaction, existing: Transaction?): Transaction {
        val account = accountDao.getById(draft.accountId)?.toDomain()
        val targetAccount = draft.targetAccountId?.let { accountDao.getById(it) }?.toDomain()
        val result = TransactionValidator.validate(
            draft = draft,
            account = account,
            category = draft.categoryId?.let { categoryDao.getById(it) }?.toDomain(),
            targetAccount = targetAccount,
            existing = existing,
        )
        if (result is ValidationResult.Invalid) throw InvalidTransactionException(result.reason)
        val isRedundantTargetAmount = draft.type == TransactionType.TRANSFER &&
            account?.currencyCode == targetAccount?.currencyCode &&
            draft.targetAmountMinor == draft.amountMinor
        return if (isRedundantTargetAmount) draft.copy(targetAmountMinor = null) else draft
    }

    private companion object {
        /**
         * Open bounds for an all-time range: every stored epoch day lies between them, and
         * `BETWEEN` keeps using the date index.
         */
        const val OPEN_START = Long.MIN_VALUE
        const val OPEN_END = Long.MAX_VALUE
    }
}
