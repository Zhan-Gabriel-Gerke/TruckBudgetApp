package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.domain.model.MonthlyBudget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BudgetRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: BudgetRepository
    private lateinit var transactions: TransactionRepository
    private var eur = 0L
    private var usd = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        repo = BudgetRepository(db)
        transactions = TransactionRepository(db, clock)
        val accounts = AccountRepository(db, clock)
        eur = accounts.insert(account("Euro card", "EUR"))
        usd = accounts.insert(account("Dollar card", "USD"))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun upsert_rejectsNonPositiveLimit() {
        assertUpsertRejected(budget(limit = 0))
        assertUpsertRejected(budget(limit = -100))
    }

    @Test
    fun upsert_rejectsIncomeAndMissingCategories() {
        assertUpsertRejected(budget(category = 15))
        assertUpsertRejected(budget(category = 20))
        assertUpsertRejected(budget(category = 999))
    }

    @Test
    fun upsert_rejectsMalformedYearMonth() {
        listOf("2026-13", "2026-00", "2026-1", "202612", "26-12", "2026/12", "2026-12-01", "", " 2026-12")
            .forEach { assertUpsertRejected(budget(month = it)) }
    }

    @Test
    fun observeForMonth_rejectsMalformedYearMonth() {
        assertThrows(IllegalArgumentException::class.java) { repo.observeForMonth("2026-13") }
        assertThrows(IllegalArgumentException::class.java) { repo.observeForMonth("12-2026") }
    }

    @Test
    fun upsert_sameCategoryMonthAndCurrency_replacesTheLimitInsteadOfAddingARow() = runTest {
        val first = repo.upsert(budget(limit = 100_00))
        val second = repo.upsert(budget(limit = 250_00))

        assertEquals(first, second)
        assertEquals(1L, db.countRows("monthly_budgets"))
        assertEquals(250_00L, repo.observeForMonth("2026-12").first().single().budget.limitMinor)
    }

    @Test
    fun upsert_withExplicitId_updatesThatBudget() = runTest {
        val id = repo.upsert(budget(limit = 100_00))

        assertEquals(id, repo.upsert(budget(limit = 75_00).copy(id = id)))

        assertEquals(75_00L, db.monthlyBudgetDao().getById(id)!!.limitMinor)
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun upsert_withAnIdThatDoesNotExist_throwsIllegalStateExceptionAndSavesNothing() = runTest {
        try {
            repo.upsert(budget().copy(id = 4242))
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
        assertEquals(0L, db.countRows("monthly_budgets"))
        assertEquals(null, db.monthlyBudgetDao().getById(4242))
    }

    @Test
    fun upsert_withAnIdWhoseNewKeyBelongsToAnotherBudget_isRejectedWithoutAConstraintError() = runTest {
        val groceries = repo.upsert(budget(category = 1, limit = 100_00))
        val dining = repo.upsert(budget(category = 2, limit = 50_00))

        try {
            repo.upsert(budget(category = 1, limit = 1).copy(id = dining))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected; an SQLiteConstraintException must not escape.
        }

        assertEquals(100_00L, db.monthlyBudgetDao().getById(groceries)!!.limitMinor)
        assertEquals(2L, db.monthlyBudgetDao().getById(dining)!!.categoryId)
        assertEquals(50_00L, db.monthlyBudgetDao().getById(dining)!!.limitMinor)
        assertEquals(2L, db.countRows("monthly_budgets"))
    }

    @Test
    fun upsert_withAnId_canMoveTheBudgetToAFreeKey() = runTest {
        val id = repo.upsert(budget(category = 1))

        assertEquals(id, repo.upsert(budget(category = 2, currency = "USD").copy(id = id)))

        val stored = db.monthlyBudgetDao().getById(id)!!
        assertEquals(2L, stored.categoryId)
        assertEquals("USD", stored.currencyCode)
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun upsert_rejectsANewBudgetForAnArchivedCategory() = runTest {
        CategoryRepository(db).archive(2)

        assertUpsertRejected(budget(category = 2))
    }

    @Test
    fun upsert_rejectsMovingAnExistingBudgetOntoAnArchivedCategory() = runTest {
        val id = repo.upsert(budget(category = 3))
        CategoryRepository(db).archive(2)

        try {
            repo.upsert(budget(category = 2).copy(id = id))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
        assertEquals(3L, db.monthlyBudgetDao().getById(id)!!.categoryId)
    }

    @Test
    fun upsert_stillUpdatesAnExistingBudgetWhoseCategoryWasArchived() = runTest {
        val id = repo.upsert(budget(category = 2, limit = 100_00))
        CategoryRepository(db).archive(2)

        // By natural key (id 0) and by explicit id.
        assertEquals(id, repo.upsert(budget(category = 2, limit = 80_00)))
        assertEquals(80_00L, db.monthlyBudgetDao().getById(id)!!.limitMinor)
        assertEquals(id, repo.upsert(budget(category = 2, limit = 60_00).copy(id = id)))
        assertEquals(60_00L, db.monthlyBudgetDao().getById(id)!!.limitMinor)
        assertEquals(1L, db.countRows("monthly_budgets"))
        // A new month would be a new row, which is rejected.
        try {
            repo.upsert(budget(category = 2, month = "2027-01"))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun upsert_differentCurrencyOrMonthOrCategory_addsSeparateBudgets() = runTest {
        val base = repo.upsert(budget())
        val otherCurrency = repo.upsert(budget(currency = "USD"))
        val otherMonth = repo.upsert(budget(month = "2027-01"))
        val otherCategory = repo.upsert(budget(category = 2))

        assertEquals(4, setOf(base, otherCurrency, otherMonth, otherCategory).size)
        assertEquals(4L, db.countRows("monthly_budgets"))
        assertEquals(3, repo.observeForMonth("2026-12").first().size)
    }

    @Test
    fun uniqueIndex_rejectsADuplicateKeyInsertedDirectly() = runTest {
        repo.upsert(budget())

        assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO monthly_budgets (category_id, year_month, currency_code, limit_minor) " +
                    "VALUES (1, '2026-12', 'EUR', 5)",
            )
        }
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun spent_countsOnlyExpensesInTheBudgetCategoryCurrencyAndMonth() = runTest {
        repo.upsert(budget(category = 1, currency = "EUR", limit = 100_00))
        repo.upsert(budget(category = 1, currency = "USD", limit = 100_00))
        repo.upsert(budget(category = 2, currency = "EUR", limit = 50_00))
        repo.upsert(budget(category = 3, currency = "EUR", limit = 10_00))

        // Counted for groceries / EUR: both month boundaries.
        transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 1)))
        transactions.insert(expense(eur, 5_00, category = 1, date = day(2026, 12, 31)))
        // Not counted: neighbouring months, other currency, other category, income, transfers.
        transactions.insert(expense(eur, 99_00, category = 1, date = day(2026, 11, 30)))
        transactions.insert(expense(eur, 99_00, category = 1, date = day(2027, 1, 1)))
        transactions.insert(expense(usd, 7_00, category = 1, date = day(2026, 12, 10)))
        transactions.insert(expense(eur, 60_00, category = 2, date = day(2026, 12, 10)))
        transactions.insert(income(eur, 1_000_00, date = day(2026, 12, 10)))
        transactions.insert(transfer(from = eur, to = usd, amount = 500_00, targetAmount = 540_00))

        val rows = repo.observeForMonth("2026-12").first()
            .associate { (it.budget.categoryId to it.budget.currencyCode) to it.spentMinor }

        assertEquals(
            mapOf(
                (1L to "EUR") to 15_00L,
                (1L to "USD") to 7_00L,
                (2L to "EUR") to 60_00L,
                (3L to "EUR") to 0L,
            ),
            rows,
        )
    }

    @Test
    fun spent_updatesReactivelyWhenAnExpenseIsAdded() = runTest {
        repo.upsert(budget(category = 1, currency = "EUR", limit = 100_00))
        val flow = repo.observeForMonth("2026-12")
        assertEquals(0L, flow.first().single().spentMinor)

        transactions.insert(expense(eur, 12_34, category = 1, date = day(2026, 12, 12)))

        assertEquals(12_34L, flow.awaitValue { it.single().spentMinor != 0L }.single().spentMinor)
    }

    @Test
    fun delete_reportsWhetherABudgetWasDeleted() = runTest {
        val id = repo.upsert(budget())

        assertTrue(repo.delete(id))
        assertFalse(repo.delete(id))
        assertEquals(0L, db.countRows("monthly_budgets"))
    }

    @Test
    fun restoreDeleted_restoresTheSameId_andRefusesDoubleRestore() = runTest {
        val id = repo.upsert(budget(limit = 100_00))
        val deleted = budget(limit = 100_00).copy(id = id)
        assertTrue(repo.delete(id))

        assertEquals(id, repo.restoreDeleted(deleted))

        assertEquals(100_00L, db.monthlyBudgetDao().getById(id)!!.limitMinor)
        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { repo.restoreDeleted(deleted) }
        }
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun restoreDeleted_withANewerBudgetAtTheSameKey_keepsTheNewerBudget() = runTest {
        val deletedId = repo.upsert(budget(limit = 100_00))
        val deleted = budget(limit = 100_00).copy(id = deletedId)
        assertTrue(repo.delete(deletedId))
        val newerId = repo.upsert(budget(limit = 250_00))

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { repo.restoreDeleted(deleted) }
        }

        assertEquals(newerId, db.monthlyBudgetDao().getByKey(1, "2026-12", "EUR")!!.id)
        assertEquals(250_00L, db.monthlyBudgetDao().getById(newerId)!!.limitMinor)
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun upsert_returnsANewIdForANewBudget() = runTest {
        val id = repo.upsert(budget())

        assertNotEquals(0L, id)
        assertNotEquals(-1L, id)
        assertEquals(id, db.monthlyBudgetDao().getByKey(1, "2026-12", "EUR")!!.id)
    }

    @Test
    fun upsert_rejectsCurrencyCodesThatAreNotIso4217() {
        listOf("eur", "EURO", "", "ABC").forEach { assertUpsertRejected(budget(currency = it)) }
    }

    private fun budget(
        category: Long = 1,
        month: String = "2026-12",
        currency: String = "EUR",
        limit: Long = 100_00,
    ) = MonthlyBudget(categoryId = category, yearMonth = month, currencyCode = currency, limitMinor = limit)

    private fun assertUpsertRejected(budget: MonthlyBudget) = runTest {
        try {
            repo.upsert(budget)
            fail("Expected IllegalArgumentException for $budget")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
        assertEquals(0L, db.countRows("monthly_budgets"))
    }
}
