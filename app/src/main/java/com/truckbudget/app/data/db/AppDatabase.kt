package com.truckbudget.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.truckbudget.app.data.db.dao.AccountDao
import com.truckbudget.app.data.db.dao.BackupDao
import com.truckbudget.app.data.db.dao.CategoryDao
import com.truckbudget.app.data.db.dao.MonthlyBudgetDao
import com.truckbudget.app.data.db.dao.TransactionDao
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.TransactionEntity

/**
 * The app's only database. The schema of every version is exported to `app/schemas/` and
 * committed; schema changes need a real migration, never a destructive fallback.
 */
@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        MonthlyBudgetEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(EnumConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun accountDao(): AccountDao

    abstract fun categoryDao(): CategoryDao

    abstract fun transactionDao(): TransactionDao

    abstract fun monthlyBudgetDao(): MonthlyBudgetDao

    /** Whole-table reads and writes for JSON backup and restore; not for normal writes. */
    abstract fun backupDao(): BackupDao

    companion object {
        /** File name of the production database. */
        const val DATABASE_NAME: String = "truck_budget.db"
    }
}
