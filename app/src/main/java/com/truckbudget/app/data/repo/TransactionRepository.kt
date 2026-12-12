package com.truckbudget.app.data.repo

import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.service.TransactionValidator
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.domain.service.ValidationResult
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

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
    fun observeMonthlyExpensesByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<CategoryExpense>> =
        transactionDao.observeMonthlyExpensesByCategory(currencyCode, startEpochDay, endEpochDay)

    suspend fun getById(id: Long): Transaction? = transactionDao.getById(id)?.toDomain()

    /**
     * Validates and inserts [draft]. An archived account, target account or category is rejected.
     * `created_at_utc` is taken from the clock unless the draft carries a non-zero value. A draft
     * id of 0 lets the database assign one.
     *
     * @return The id of the new transaction.
     * @throws InvalidTransactionException If the draft breaks a validation rule.
     */
    suspend fun insert(draft: Transaction): Long = database.withTransaction {
        validate(draft, existing = null)
        val createdAtUtc = if (draft.createdAtUtc != 0L) draft.createdAtUtc else clock.millis()
        transactionDao.insert(draft.copy(createdAtUtc = createdAtUtc).toEntity())
    }

    /**
     * Validates [draft] and overwrites the stored transaction with the same id. An archived
     * reference is rejected only when it differs from the stored row's value, so an old
     * transaction on an archived account can still be edited. The stored `created_at_utc` is
     * always kept; the draft's value is ignored.
     *
     * @throws IllegalStateException If no transaction has the draft's id.
     * @throws InvalidTransactionException If the draft breaks a validation rule.
     */
    suspend fun update(draft: Transaction): Unit = database.withTransaction {
        val existing = transactionDao.getById(draft.id)
            ?: throw IllegalStateException("Transaction ${draft.id} does not exist")
        validate(draft, existing.toDomain())
        transactionDao.update(draft.copy(createdAtUtc = existing.createdAtUtc).toEntity())
    }

    /** @return `true` if a transaction was deleted. */
    suspend fun deleteById(id: Long): Boolean = transactionDao.deleteById(id) > 0

    /**
     * Loads the referenced account, target account and category and runs the validator. Must run
     * inside the caller's database transaction.
     *
     * @param existing The stored row on update, so that unchanged archived references pass.
     */
    private suspend fun validate(draft: Transaction, existing: Transaction?) {
        val result = TransactionValidator.validate(
            draft = draft,
            account = accountDao.getById(draft.accountId)?.toDomain(),
            category = draft.categoryId?.let { categoryDao.getById(it) }?.toDomain(),
            targetAccount = draft.targetAccountId?.let { accountDao.getById(it) }?.toDomain(),
            existing = existing,
        )
        if (result is ValidationResult.Invalid) throw InvalidTransactionException(result.reason)
    }
}
