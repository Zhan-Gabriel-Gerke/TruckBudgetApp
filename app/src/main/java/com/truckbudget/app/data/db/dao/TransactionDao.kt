package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.truckbudget.app.data.db.entity.CategoryExpense
import com.truckbudget.app.data.db.entity.DailyCategoryExpense
import com.truckbudget.app.data.db.entity.LedgerExportRow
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
    fun observeExpensesByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<CategoryExpense>>

    /**
     * Expenses per category and day for accounts in [currencyCode], dated between
     * [startEpochDay] and [endEpochDay] inclusive. Transfers and income are excluded; archived
     * categories are included and flagged. When [yearMonth] (`YYYY-MM`) is given, each row
     * carries its category's budget limit for that month and currency, or `null`.
     *
     * The spending page reads everything from this one query (category totals, the overall
     * total, the trend and the budget flags), so a single database change updates them all in
     * the same emission and they never disagree, not even for a frame.
     */
    @Query(
        """
        SELECT
          c.id AS category_id,
          c.name AS category_name,
          c.icon_key AS icon_key,
          c.is_archived AS category_archived,
          t.date_epoch_day AS epoch_day,
          SUM(t.amount_minor) AS total_minor,
          COUNT(*) AS entry_count,
          (
            SELECT b.limit_minor FROM monthly_budgets b
            WHERE b.category_id = c.id
              AND b.currency_code = :currencyCode
              AND b.year_month = :yearMonth
          ) AS limit_minor
        FROM transactions t
        INNER JOIN categories c ON c.id = t.category_id
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE t.type = 'EXPENSE'
          AND a.currency_code = :currencyCode
          AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
        GROUP BY c.id, t.date_epoch_day
        ORDER BY c.id ASC, t.date_epoch_day ASC
        """,
    )
    fun observeDailyExpensesByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
        yearMonth: String?,
    ): Flow<List<DailyCategoryExpense>>

    /**
     * The expenses of one category on accounts in [currencyCode], dated between [startEpochDay]
     * and [endEpochDay] inclusive, in feed order: newest date first, then newest creation time,
     * then highest id.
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
        WHERE t.type = 'EXPENSE'
          AND t.category_id = :categoryId
          AND a.currency_code = :currencyCode
          AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
        ORDER BY t.date_epoch_day DESC, t.created_at_utc DESC, t.id DESC
        """,
    )
    fun observeCategoryExpenses(
        categoryId: Long,
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<TransactionWithDetails>>

    /**
     * Every entry that moves money in [currencyCode] (on its own account or, for a transfer, on
     * the receiving one), dated between [startEpochDay] and [endEpochDay] inclusive, oldest first.
     */
    @Query(
        """
        SELECT
          t.*,
          a.name AS account_name,
          ta.name AS target_account_name,
          c.name AS category_name,
          c.icon_key AS category_icon_key,
          c.color_hex AS category_color_hex,
          a.currency_code AS account_currency,
          ta.currency_code AS target_currency
        FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        LEFT JOIN accounts ta ON ta.id = t.target_account_id
        LEFT JOIN categories c ON c.id = t.category_id
        WHERE (a.currency_code = :currencyCode OR ta.currency_code = :currencyCode)
          AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
        ORDER BY t.date_epoch_day ASC, t.created_at_utc ASC, t.id ASC
        """,
    )
    suspend fun entriesForExport(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): List<LedgerExportRow>
}
