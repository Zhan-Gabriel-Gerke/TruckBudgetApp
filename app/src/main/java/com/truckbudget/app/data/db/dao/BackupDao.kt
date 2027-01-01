package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.TransactionEntity

/**
 * Whole-table access for JSON backup and restore only. Inserts keep the rows' own ids, which
 * must be greater than 0. Nothing here validates: the backup service checks a file completely
 * before it writes, and runs every call of one export or import inside a single transaction.
 */
@Dao
interface BackupDao {

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun allAccounts(): List<AccountEntity>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun allTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM monthly_budgets ORDER BY id ASC")
    suspend fun allMonthlyBudgets(): List<MonthlyBudgetEntity>

    @Query("SELECT * FROM recurring_rules ORDER BY id ASC")
    suspend fun allRecurringRules(): List<RecurringRuleEntity>

    @Query("DELETE FROM recurring_rules")
    suspend fun deleteAllRecurringRules()

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM monthly_budgets")
    suspend fun deleteAllMonthlyBudgets()

    @Query("DELETE FROM accounts")
    suspend fun deleteAllAccounts()

    @Query("DELETE FROM categories")
    suspend fun deleteAllCategories()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccounts(accounts: List<AccountEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactions(transactions: List<TransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMonthlyBudgets(budgets: List<MonthlyBudgetEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRecurringRules(rules: List<RecurringRuleEntity>)
}
