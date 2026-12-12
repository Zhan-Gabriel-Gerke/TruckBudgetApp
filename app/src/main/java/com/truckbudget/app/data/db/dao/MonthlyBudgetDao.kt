package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.truckbudget.app.data.db.entity.BudgetWithSpent
import com.truckbudget.app.data.db.entity.CategorySpent
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import kotlinx.coroutines.flow.Flow

/**
 * Raw access to monthly budgets. Writes must go through the budget repository, which validates
 * them.
 */
@Dao
interface MonthlyBudgetDao {

    /**
     * Inserts [budget], or updates the row with the same primary key.
     *
     * @return The new row id, or -1 when an existing row was updated.
     */
    @Upsert
    suspend fun upsert(budget: MonthlyBudgetEntity): Long

    /** @return The number of rows deleted: 1, or 0 if no budget has this id. */
    @Query("DELETE FROM monthly_budgets WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM monthly_budgets WHERE id = :id")
    suspend fun getById(id: Long): MonthlyBudgetEntity?

    /** The budget for one category, month and currency: the unique key of the table. */
    @Query(
        """
        SELECT * FROM monthly_budgets
        WHERE category_id = :categoryId
          AND year_month = :yearMonth
          AND currency_code = :currencyCode
        """,
    )
    suspend fun getByKey(
        categoryId: Long,
        yearMonth: String,
        currencyCode: String,
    ): MonthlyBudgetEntity?

    /** Budgets of one month (`YYYY-MM`), in category order. */
    @Query(
        """
        SELECT * FROM monthly_budgets
        WHERE year_month = :yearMonth
        ORDER BY category_id ASC, currency_code ASC
        """,
    )
    fun observeForMonth(yearMonth: String): Flow<List<MonthlyBudgetEntity>>

    /**
     * Spent amount per expense category for accounts in [currencyCode] with an accounting date
     * between [startEpochDay] and [endEpochDay], both inclusive. Categories with no expense in
     * the range are absent.
     */
    @Query(
        """
        SELECT t.category_id AS category_id, SUM(t.amount_minor) AS spent_minor
        FROM transactions t
        INNER JOIN accounts a ON a.id = t.account_id
        WHERE t.type = 'EXPENSE'
          AND t.category_id IS NOT NULL
          AND a.currency_code = :currencyCode
          AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
        GROUP BY t.category_id
        ORDER BY t.category_id ASC
        """,
    )
    fun observeSpentByCategory(
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<CategorySpent>>

    /**
     * Budgets of [yearMonth], each with what was spent against it: `EXPENSE` transactions in the
     * budget's category, on accounts in the budget's own currency, dated between [startEpochDay]
     * and [endEpochDay] inclusive (the bounds of [yearMonth]). A budget with no expense has 0.
     */
    @Query(
        """
        SELECT
          b.*,
          COALESCE((
            SELECT SUM(t.amount_minor)
            FROM transactions t
            INNER JOIN accounts a ON a.id = t.account_id
            WHERE t.type = 'EXPENSE'
              AND t.category_id = b.category_id
              AND a.currency_code = b.currency_code
              AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
          ), 0) AS spent_minor
        FROM monthly_budgets b
        WHERE b.year_month = :yearMonth
        ORDER BY b.category_id ASC, b.currency_code ASC
        """,
    )
    fun observeWithSpent(
        yearMonth: String,
        startEpochDay: Long,
        endEpochDay: Long,
    ): Flow<List<BudgetWithSpent>>
}
