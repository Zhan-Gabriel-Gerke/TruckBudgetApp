package com.truckbudget.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DatabaseSeeder
import com.truckbudget.app.data.db.dao.AccountDao
import com.truckbudget.app.data.db.dao.CategoryDao
import com.truckbudget.app.data.db.dao.MonthlyBudgetDao
import com.truckbudget.app.data.db.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideUserPreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) {
        context.preferencesDataStoreFile("user_preferences")
    }

    /**
     * A single injectable clock keeps time-dependent logic testable. Its instant is UTC (used for
     * `created_at_utc`); its zone is the device's, so `LocalDate.now(clock)` is the person's
     * local "today" for accounting dates.
     */
    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemDefaultZone()

    /**
     * The production database. New databases are seeded with the default categories. There are
     * no migrations yet and no destructive fallback: a schema change needs a real migration.
     */
    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
    ): AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
        .addCallback(DatabaseSeeder())
        .build()

    @Provides
    fun provideAccountDao(database: AppDatabase): AccountDao = database.accountDao()

    @Provides
    fun provideCategoryDao(database: AppDatabase): CategoryDao = database.categoryDao()

    @Provides
    fun provideTransactionDao(database: AppDatabase): TransactionDao = database.transactionDao()

    @Provides
    fun provideMonthlyBudgetDao(database: AppDatabase): MonthlyBudgetDao =
        database.monthlyBudgetDao()
}
