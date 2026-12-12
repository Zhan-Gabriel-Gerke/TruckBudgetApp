package com.truckbudget.app.data.db

import android.database.sqlite.SQLiteConstraintException
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.queryLong
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.BudgetRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.MonthlyBudget
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Foreign keys at the SQL level. The repositories only archive accounts and categories, so these
 * deletes are issued as raw SQL to prove the schema itself protects history.
 */
@RunWith(RobolectricTestRunner::class)
class ForeignKeyConstraintsTest {

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun foreignKeys_areEnforced() {
        assertEquals(1L, db.queryLong("PRAGMA foreign_keys"))
    }

    @Test
    fun deletingAnAccountWithTransactions_isRestricted() = runTest {
        val a = accounts.insert(account("A", "EUR"))
        transactions.insert(expense(a, 100))

        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = $a")
        }
        assertEquals(1L, db.countRows("accounts"))
    }

    @Test
    fun deletingTheTargetAccountOfATransfer_isRestricted() = runTest {
        val a = accounts.insert(account("A", "EUR"))
        val b = accounts.insert(account("B", "EUR"))
        transactions.insert(transfer(from = a, to = b, amount = 100))

        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = $b")
        }
        assertEquals(2L, db.countRows("accounts"))
    }

    @Test
    fun deletingAnAccountWithoutTransactions_isAllowed() = runTest {
        val a = accounts.insert(account("A", "EUR"))

        db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = $a")

        assertEquals(0L, db.countRows("accounts"))
    }

    @Test
    fun deletingACategoryWithTransactions_isRestricted() = runTest {
        val a = accounts.insert(account("A", "EUR"))
        transactions.insert(expense(a, 100, category = 2))

        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL("DELETE FROM categories WHERE id = 2")
        }
        assertEquals(20L, db.countRows("categories"))
    }

    @Test
    fun deletingACategory_cascadesToItsBudgets() = runTest {
        BudgetRepository(db).upsert(
            MonthlyBudget(categoryId = 5, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 100),
        )
        BudgetRepository(db).upsert(
            MonthlyBudget(categoryId = 6, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 100),
        )

        db.openHelper.writableDatabase.execSQL("DELETE FROM categories WHERE id = 5")

        assertEquals(1L, db.countRows("monthly_budgets"))
        assertEquals(6L, db.queryLong("SELECT category_id FROM monthly_budgets"))
    }

    @Test
    fun insertingATransactionWithAnUnknownAccount_failsAtTheSqlLevel() {
        assertThrows(SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO transactions (type, amount_minor, account_id, category_id, " +
                    "date_epoch_day, created_at_utc) VALUES ('EXPENSE', 1, 999, 1, 0, 0)",
            )
        }
        assertEquals(0L, db.countRows("transactions"))
    }
}
