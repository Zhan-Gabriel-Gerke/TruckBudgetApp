package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.db.MutableClock
import com.truckbudget.app.domain.model.DailyCategorySpend
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.service.SpendingReportCalculator
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The spending page's queries: per-category, per-day expenses with budget limits, and the
 * drill-down into one category. Both are read through the repository, as the pages read them.
 */
@RunWith(RobolectricTestRunner::class)
class SpendingQueriesTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var budgets: BudgetRepository
    private lateinit var categories: CategoryRepository
    private var eur = 0L
    private var eur2 = 0L
    private var usd = 0L

    private val dec1 = day(2026, 12, 1)
    private val dec31 = day(2026, 12, 31)
    private val december = YearMonth.of(2026, 12)

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = MutableClock()
        val accounts = AccountRepository(db, clock)
        repo = TransactionRepository(db, clock)
        budgets = BudgetRepository(db)
        categories = CategoryRepository(db)
        eur = accounts.insert(account("Euro card", "EUR"))
        eur2 = accounts.insert(account("Euro cash", "EUR"))
        usd = accounts.insert(account("Dollar card", "USD"))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun daily(currency: String = "EUR", start: Long? = dec1, end: Long? = dec31, month: YearMonth? = null) =
        repo.observeDailySpending(currency, start, end, month).first()

    private fun List<DailyCategorySpend>.keyed() = map { Triple(it.categoryId, it.epochDay, it.totalMinor) }

    @Test
    fun daily_groupsByCategoryAndDay_acrossAccountsOfTheCurrency_onlyExpenses_inclusiveRange() = runTest {
        repo.insert(expense(eur, 1_000, category = 1, date = dec1))
        repo.insert(expense(eur2, 500, category = 1, date = dec1))
        repo.insert(expense(eur, 300, category = 1, date = dec31))
        repo.insert(expense(eur, 3_000, category = 2, date = day(2026, 12, 15)))
        // Outside the range, another currency, income and transfers: none of them count.
        repo.insert(expense(eur, 777, category = 1, date = dec1 - 1))
        repo.insert(expense(eur, 888, category = 1, date = dec31 + 1))
        repo.insert(expense(usd, 9_999, category = 1, date = dec1))
        repo.insert(income(eur, 50_000, date = dec1))
        repo.insert(transfer(from = eur, to = eur2, amount = 20_000, date = dec1))
        repo.insert(transfer(from = eur, to = usd, amount = 20_000, targetAmount = 21_000, date = dec1))

        val rows = daily()

        assertEquals(
            listOf(Triple(1L, dec1, 1_500L), Triple(1L, dec31, 300L), Triple(2L, day(2026, 12, 15), 3_000L)),
            rows.keyed(),
        )
        assertEquals(listOf(2, 1, 1), rows.map { it.entryCount })
        assertEquals(listOf("Groceries", "Groceries", "Dining"), rows.map { it.categoryName })
        assertEquals(listOf(9_999L), daily("USD").map { it.totalMinor })
    }

    @Test
    fun daily_withOpenBounds_isAllTime() = runTest {
        repo.insert(expense(eur, 100, category = 1, date = day(1999, 1, 1)))
        repo.insert(expense(eur, 200, category = 1, date = day(2026, 12, 12)))
        repo.insert(expense(eur, 400, category = 1, date = day(2099, 12, 31)))

        val rows = daily(start = null, end = null)

        assertEquals(700L, rows.sumOf { it.totalMinor })
        assertEquals(3, rows.size)
    }

    @Test
    fun daily_archivedCategories_stayIn_andAreFlagged() = runTest {
        repo.insert(expense(eur, 100, category = 3, date = dec1))
        categories.archive(3)

        val row = daily().single()

        assertEquals(3L, row.categoryId)
        assertTrue(row.isCategoryArchived)
    }

    @Test
    fun daily_carriesTheBudgetLimit_onlyForTheAskedMonthAndCurrency() = runTest {
        repo.insert(expense(eur, 100, category = 1, date = dec1))
        repo.insert(expense(eur, 100, category = 2, date = dec1))
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 80))
        // Same category, other currency and other month: never attached to the EUR December rows.
        budgets.upsert(MonthlyBudget(categoryId = 2, yearMonth = "2026-12", currencyCode = "USD", limitMinor = 5))
        budgets.upsert(MonthlyBudget(categoryId = 2, yearMonth = "2026-11", currencyCode = "EUR", limitMinor = 5))

        val withBudgets = daily(month = december).associateBy { it.categoryId }
        assertEquals(80L, withBudgets.getValue(1).budgetLimitMinor)
        assertNull(withBudgets.getValue(2).budgetLimitMinor)

        // Without a month, no limit is attached at all.
        assertTrue(daily().all { it.budgetLimitMinor == null })
    }

    @Test
    fun daily_reEmits_whenAnEntryIsAddedEditedOrDeleted_andWhenABudgetChanges() = runTest {
        val flow = repo.observeDailySpending("EUR", dec1, dec31, december)
        val id = repo.insert(expense(eur, 100, category = 1, date = dec1))
        flow.awaitValue { it.sumOf { row -> row.totalMinor } == 100L }

        // Amount.
        repo.update(repo.getById(id)!!.copy(amountMinor = 250))
        flow.awaitValue { it.singleOrNull()?.totalMinor == 250L }

        // Category.
        repo.update(repo.getById(id)!!.copy(categoryId = 2))
        flow.awaitValue { it.singleOrNull()?.categoryId == 2L }

        // Date, out of the range.
        repo.update(repo.getById(id)!!.copy(dateEpochDay = dec31 + 1))
        flow.awaitValue { it.isEmpty() }

        // Account in another currency.
        repo.update(repo.getById(id)!!.copy(dateEpochDay = dec1, accountId = usd))
        flow.awaitValue { it.isEmpty() }
        repo.update(repo.getById(id)!!.copy(accountId = eur))
        flow.awaitValue { it.size == 1 }

        // A budget limit written later reaches the same rows.
        budgets.upsert(MonthlyBudget(categoryId = 2, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 99))
        flow.awaitValue { it.singleOrNull()?.budgetLimitMinor == 99L }

        repo.deleteById(id)
        flow.awaitValue { it.isEmpty() }
    }

    @Test
    fun daily_sumPastLong_failsTheQuery_insteadOfWrapping() = runTest {
        repo.insert(expense(eur, Long.MAX_VALUE, category = 1, date = dec1))
        repo.insert(expense(eur2, 1, category = 1, date = dec1))

        // SQLite refuses the integer overflow; the spending page turns this into its error state.
        assertThrows(Exception::class.java) {
            kotlinx.coroutines.runBlocking { daily() }
        }
    }

    @Test
    fun drillDown_returnsOnlyItsCategoryCurrencyAndRange_newestFirst_addingUpToTheLine() = runTest {
        val a = repo.insert(expense(eur, 100, category = 1, date = dec1))
        val b = repo.insert(expense(eur2, 200, category = 1, date = day(2026, 12, 20)))
        val c = repo.insert(expense(eur, 300, category = 1, date = day(2026, 12, 20)))
        repo.insert(expense(eur, 999, category = 2, date = dec1))
        repo.insert(expense(usd, 999, category = 1, date = dec1))
        repo.insert(expense(eur, 999, category = 1, date = dec31 + 1))

        val rows = repo.observeCategoryExpenses(1, "EUR", dec1, dec31).first()

        assertEquals(listOf(c, b, a), rows.map { it.transaction.id })
        // The drill-down adds up to the category's line on the spending page.
        val line = SpendingReportCalculator.build(daily()).categories.first { it.categoryId == 1L }
        assertEquals(line.totalMinor, rows.sumOf { it.transaction.amountMinor })
        assertEquals(line.entryCount, rows.size)
    }

    @Test
    fun drillDown_allTime_usesOpenBounds() = runTest {
        repo.insert(expense(eur, 100, category = 1, date = day(1990, 1, 1)))
        repo.insert(expense(eur, 200, category = 1, date = day(2090, 1, 1)))
        repo.insert(expense(eur, 400, category = 2, date = day(2026, 1, 1)))

        val rows = repo.observeCategoryExpenses(1, "EUR", null, null).first()

        assertEquals(listOf(200L, 100L), rows.map { it.transaction.amountMinor })
    }

    @Test
    fun drillDown_isLive() = runTest {
        val flow = repo.observeCategoryExpenses(1, "EUR", null, null)
        val id = repo.insert(expense(eur, 100, category = 1, date = dec1))
        flow.awaitValue { it.size == 1 }
        repo.update(repo.getById(id)!!.copy(categoryId = 2))
        flow.awaitValue { it.isEmpty() }
    }

    @Test
    fun copyFromPreviousMonth_skipsArchivedCategories_andRejectsABadMonthOrCurrency() = runTest {
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-11", currencyCode = "EUR", limitMinor = 10))
        budgets.upsert(MonthlyBudget(categoryId = 3, yearMonth = "2026-11", currencyCode = "EUR", limitMinor = 30))
        categories.archive(3)

        assertEquals(1, budgets.copyFromPreviousMonth("2026-12", "EUR"))
        // Nothing left to copy the second time.
        assertEquals(0, budgets.copyFromPreviousMonth("2026-12", "EUR"))
        // January copies from December across the year boundary.
        assertEquals(1, budgets.copyFromPreviousMonth("2027-01", "EUR"))

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { budgets.copyFromPreviousMonth("2026-13", "EUR") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { budgets.copyFromPreviousMonth("2026-12", "XXX") }
        }
    }
}
