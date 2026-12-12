package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.data.db.entity.TransactionWithDetails
import kotlinx.coroutines.flow.Flow

/**
 * Raw access to the ledger. Writes must go through the transaction repository, which validates
 * every insert and update.
 */
@Dao
interface TransactionDao {

    /**
     * Every transaction, newest accounting date first, then newest creation time first, then
     * highest id first so that rows with equal date and creation time keep a stable order.
     */
    @Query(
        """
        SELECT
          t.*,
          a.name AS account_name,
          ta.name AS target_account_name,
          c.name AS category_name,
          c.icon_key AS category_icon_key,
          c.color_hex AS category_color_hex
        FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        LEFT JOIN accounts ta ON ta.id = t.target_account_id
        LEFT JOIN categories c ON c.id = t.category_id
        ORDER BY t.date_epoch_day DESC, t.created_at_utc DESC, t.id DESC
        """,
    )
    fun observeFeed(): Flow<List<TransactionWithDetails>>

    /** @return The new row id. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(transaction: TransactionEntity): Long

    /** @return The number of rows updated: 1, or 0 if no transaction has this id. */
    @Update
    suspend fun update(transaction: TransactionEntity): Int

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    /** @return The number of rows deleted: 1, or 0 if no transaction has this id. */
    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** The number of transactions that use [accountId] as `account_id` or `target_account_id`. */
    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE account_id = :accountId OR target_account_id = :accountId
        """,
    )
    suspend fun countReferencingAccount(accountId: Long): Int

    /**
     * Expenses per category for accounts in [currencyCode] with an accounting date between
     * [startEpochDay] and [endEpochDay], both inclusive (specification section 5.2). Transfers
     * and income are excluded. Largest total first.
     */
    @Query(
        """
        SELECT
          c.id AS category_id,
          c.name AS category_name,
          c.icon_key,
          c.color_hex,
          SUM(t.amount_minor) AS total_minor
        FROM transactions t
        INNER JOIN categories c ON c.id = t.category_id
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE t.type = 'EXPENSE'
          AND a.currency_code = :currencyCode
          AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
        GROUP BY c.id
        ORDER BY total_minor DESC, c.id ASC
        """,
    )
    fun observeMonthlyExpensesByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<CategoryExpense>>
}
