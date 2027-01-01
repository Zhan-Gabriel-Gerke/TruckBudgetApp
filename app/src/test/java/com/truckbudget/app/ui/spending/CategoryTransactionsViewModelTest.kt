package com.truckbudget.app.ui.spending

import androidx.lifecycle.SavedStateHandle
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.MainDispatcherRule
import com.truckbudget.app.ui.ledger.LedgerNotices
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CategoryTransactionsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var categories: CategoryRepository
    private lateinit var notices: LedgerNotices
    private val today = MutableStateFlow(LocalDate.of(2026, 12, 12))
    private var eur = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        categories = CategoryRepository(db)
        notices = LedgerNotices()
        eur = accounts.insert(account("Card", "EUR"))
    }

    @After
    fun tearDown() {
        mainDispatcher.stopViewModels()
        db.close()
    }

    private fun viewModel(args: Map<String, Any?>) = mainDispatcher.track(CategoryTransactionsViewModel(
        SavedStateHandle(args),
        categories,
        transactions,
        LocalDays { today },
        notices,
    ))

    private fun route(period: DatePeriod, categoryId: Long = 1, currency: String = "EUR") = buildMap<String, Any?> {
        put("categoryId", categoryId)
        put("currencyCode", currency)
        put("periodKind", period.kind.name)
        period.startEpochDay?.let { put("startEpochDay", it) }
        period.endEpochDay?.let { put("endEpochDay", it) }
    }

    private fun TestScope.subscribe(vm: CategoryTransactionsViewModel) {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    @Test
    fun month_showsOnlyTheCategorysEntriesInTheRange_byDay_withTheirTotal() = runTest {
        transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 12)))
        transactions.insert(expense(eur, 20_00, category = 1, date = day(2026, 12, 11)))
        transactions.insert(expense(eur, 5_00, category = 1, date = day(2026, 12, 11)))
        transactions.insert(expense(eur, 99_00, category = 2, date = day(2026, 12, 11)))
        transactions.insert(expense(eur, 99_00, category = 1, date = day(2026, 11, 30)))
        val vm = viewModel(route(DatePeriod.Month(YearMonth.of(2026, 12))))
        subscribe(vm)

        val page = vm.uiState.awaitValue { it.page?.entryCount == 3 }.page!!

        assertEquals("Groceries", page.categoryName)
        assertEquals(35_00L, page.totalMinor)
        assertEquals(listOf(day(2026, 12, 12), day(2026, 12, 11)), page.days.map { it.epochDay })
        assertEquals(listOf(1, 2), page.days.map { it.entries.size })
        // Each day head nets the day's expenses.
        assertEquals(-25_00L, page.days[1].nets.single().minor)
    }

    @Test
    fun allTime_hasOpenBounds_andShowsEveryDate() = runTest {
        transactions.insert(expense(eur, 1_00, category = 1, date = day(1995, 5, 5)))
        transactions.insert(expense(eur, 2_00, category = 1, date = day(2026, 12, 1)))
        transactions.insert(expense(eur, 4_00, category = 1, date = day(2080, 1, 1)))
        val vm = viewModel(route(DatePeriod.AllTime))
        subscribe(vm)

        val page = vm.uiState.awaitValue { it.page?.entryCount == 3 }.page!!

        assertEquals(DatePeriod.AllTime, page.period)
        assertEquals(7_00L, page.totalMinor)
    }

    @Test
    fun aDamagedRoute_showsNoPage_ratherThanTheWrongDates() = runTest {
        // A "month" that starts mid-month.
        val vm = viewModel(
            mapOf(
                "categoryId" to 1L,
                "currencyCode" to "EUR",
                "periodKind" to PeriodKind.MONTH.name,
                "startEpochDay" to day(2026, 12, 5),
                "endEpochDay" to day(2026, 12, 31),
            ),
        )
        subscribe(vm)

        val state = vm.uiState.awaitValue { !it.isLoading }

        assertNull(state.page)
    }

    @Test
    fun totalsPastLong_showTheErrorPage_andRecoverWhenTheDataChanges() = runTest {
        val cash = accounts.insert(account("Cash", "EUR"))
        transactions.insert(expense(eur, Long.MAX_VALUE, category = 1, date = day(2026, 12, 2)))
        val tipOver = transactions.insert(expense(cash, 1, category = 1, date = day(2026, 12, 3)))
        val vm = viewModel(route(DatePeriod.Month(YearMonth.of(2026, 12))))
        subscribe(vm)
        vm.uiState.awaitValue { it.page?.isError == true }

        transactions.deleteById(tipOver)

        val page = vm.uiState.awaitValue { it.page?.isError == false }.page!!
        assertEquals(Long.MAX_VALUE, page.totalMinor)
    }

    @Test
    fun anEntryMovedToAnotherCategory_leavesThePageLive() = runTest {
        val id = transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 12)))
        val vm = viewModel(route(DatePeriod.Month(YearMonth.of(2026, 12))))
        subscribe(vm)
        vm.uiState.awaitValue { it.page?.entryCount == 1 }

        transactions.update(transactions.getById(id)!!.copy(categoryId = 2))

        val page = vm.uiState.awaitValue { it.page?.entryCount == 0 }.page!!
        assertTrue(page.days.isEmpty())
        assertEquals(0L, page.totalMinor)
    }

    @Test
    fun anUndoJustBeforeLeavingThePage_stillWritesTheEntryBack() = runTest {
        val id = transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 12)))
        val vm = viewModel(route(DatePeriod.Month(YearMonth.of(2026, 12))))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        notices.offerUndo(deleted)

        vm.undoDelete(notices.undos.value.single().key)
        mainDispatcher.stopViewModels()

        assertEquals(deleted, transactions.getById(id))
    }

    @Test
    fun aDeleteHere_canBeUndoneHere() = runTest {
        val id = transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 12)))
        val vm = viewModel(route(DatePeriod.Month(YearMonth.of(2026, 12))))
        subscribe(vm)
        vm.uiState.awaitValue { it.page?.entryCount == 1 }
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        notices.offerUndo(deleted)

        val offer = vm.uiState.awaitValue { it.undo != null && it.page?.entryCount == 0 }.undo!!
        vm.undoDelete(offer.key)

        val restored = vm.uiState.awaitValue { it.page?.entryCount == 1 && it.undo == null }
        assertEquals(id, restored.page!!.days.single().entries.single().id)
    }
}
