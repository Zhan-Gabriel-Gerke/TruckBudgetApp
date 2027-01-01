package com.truckbudget.app.ui.spending

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.backup.CsvExporter
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.BudgetRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.DatePeriod
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.model.PeriodKind
import com.truckbudget.app.domain.service.BucketSize
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.MainDispatcherRule
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Collections
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpendingViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferences: UserPreferencesRepository
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var budgets: BudgetRepository
    private lateinit var defaultLocale: Locale

    /** "Today" as the test sets it; the production ticker moves it at local midnight. */
    private val today = MutableStateFlow(LocalDate.of(2026, 12, 12))
    private val december = YearMonth.of(2026, 12)

    @Before
    fun setUp() {
        defaultLocale = Locale.getDefault()
        // Weeks start on Monday in the UK.
        Locale.setDefault(Locale.UK)
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        preferences = UserPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = dataStoreScope) {
                File(temporaryFolder.root, "user_preferences.preferences_pb")
            },
        )
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        budgets = BudgetRepository(db)
    }

    @After
    fun tearDown() {
        Locale.setDefault(defaultLocale)
        dataStoreScope.cancel()
        mainDispatcher.stopViewModels()
        db.close()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        mainDispatcher.track(SpendingViewModel(handle, accounts, transactions, preferences, LocalDays { today }, CsvExporter(transactions, Dispatchers.IO)))

    private fun TestScope.subscribe(vm: SpendingViewModel) {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    private suspend fun SpendingViewModel.await(predicate: (SpendingPage) -> Boolean): SpendingPage =
        uiState.awaitValue(predicate = { state -> state.page?.let(predicate) == true }).page!!

    @Test
    fun noAccounts_hasNoCurrency() = runTest {
        val vm = viewModel()
        subscribe(vm)

        val page = vm.await { true }

        assertFalse(page.hasAccounts)
        assertNull(page.currencyCode)
        assertTrue(page.report.isEmpty)
    }

    @Test
    fun opensOnTheCurrentMonth_withTheBreakdownSortedAndSharesSummingTo100() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 30_00, category = 1, date = day(2026, 12, 1)))
        transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 2)))
        transactions.insert(expense(eur, 60_00, category = 2, date = day(2026, 12, 2)))
        transactions.insert(expense(eur, 1, category = 3, date = day(2026, 12, 3)))
        // Not spending: income, a transfer, another month.
        transactions.insert(income(eur, 1_000_00, date = day(2026, 12, 1)))
        val other = accounts.insert(account("Savings", "EUR"))
        transactions.insert(transfer(eur, other, 500_00, date = day(2026, 12, 1)))
        transactions.insert(expense(eur, 99_00, category = 1, date = day(2026, 11, 30)))
        val vm = viewModel()
        subscribe(vm)

        val page = vm.await { it.report.entryCount == 4 }

        assertEquals(DatePeriod.Month(december), page.period)
        assertTrue(page.isCurrentPeriod)
        assertEquals(100_01L, page.report.totalMinor)
        assertEquals(listOf(2L, 1L, 3L), page.report.categories.map { it.categoryId })
        assertEquals(1000, page.report.categories.sumOf { it.shareTenths })
        assertTrue(page.report.categories.last().isBelowShownPrecision)
        val trend = page.trend!!
        assertEquals(BucketSize.DAY, trend.size)
        assertEquals(31, trend.buckets.size)
        assertEquals(70_00L, trend.buckets[1].totalMinor)
    }

    @Test
    fun periodKinds_eachAddUpTheirOwnDates() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 1_00, category = 1, date = day(2026, 12, 12)))
        transactions.insert(expense(eur, 2_00, category = 1, date = day(2026, 12, 7)))
        transactions.insert(expense(eur, 4_00, category = 1, date = day(2026, 6, 1)))
        transactions.insert(expense(eur, 8_00, category = 1, date = day(2019, 1, 1)))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.report.totalMinor == 3_00L }

        vm.selectKind(PeriodKind.DAY)
        val dayPage = vm.await { it.period is DatePeriod.Day }
        assertEquals(1_00L, dayPage.report.totalMinor)
        // A single day gets no trend strip.
        assertNull(dayPage.trend)

        vm.selectKind(PeriodKind.WEEK)
        val week = vm.await { it.period is DatePeriod.Week }
        assertEquals(LocalDate.of(2026, 12, 7), week.period.start)
        assertEquals(3_00L, week.report.totalMinor)
        assertEquals(7, week.trend!!.buckets.size)

        vm.selectKind(PeriodKind.YEAR)
        val year = vm.await { it.period is DatePeriod.Year }
        assertEquals(7_00L, year.report.totalMinor)
        assertEquals(BucketSize.MONTH, year.trend!!.size)

        vm.selectKind(PeriodKind.ALL_TIME)
        val all = vm.await { it.period == DatePeriod.AllTime }
        assertEquals(15_00L, all.report.totalMinor)
        assertFalse(all.canMove)
        assertEquals(BucketSize.YEAR, all.trend!!.size)
    }

    @Test
    fun weeksStartOnTheLocalesFirstDay() = runTest {
        Locale.setDefault(Locale.US)
        accounts.insert(account("Card", "EUR"))
        val vm = viewModel()
        subscribe(vm)

        vm.selectKind(PeriodKind.WEEK)
        val week = vm.await { it.period is DatePeriod.Week }

        assertEquals(DayOfWeek.SUNDAY, week.firstDayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 6), week.period.start)
    }

    @Test
    fun aStepAfterALocaleChange_startsFromTheWeekOnScreen_andSkipsNone() = runTest {
        // A Sunday: the last day of a UK week and the first day of a US one.
        today.value = LocalDate.of(2026, 12, 13)
        accounts.insert(account("Card", "EUR"))
        val vm = viewModel()
        subscribe(vm)
        vm.selectKind(PeriodKind.WEEK)
        vm.await { it.period.start == LocalDate.of(2026, 12, 7) }

        Locale.setDefault(Locale.US)
        vm.next()

        val next = vm.await { it.period is DatePeriod.Week && it.period.start != LocalDate.of(2026, 12, 7) }
        assertEquals(LocalDate.of(2026, 12, 13), next.period.start)
    }

    @Test
    fun previousAndNext_move_andBackToCurrentFollowsTodayAcrossMidnight() = runTest {
        accounts.insert(account("Card", "EUR"))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.currencyCode == "EUR" }

        vm.previous()
        val november = vm.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }
        assertFalse(november.isCurrentPeriod)

        vm.next()
        assertTrue(vm.await { it.period == DatePeriod.Month(december) }.isCurrentPeriod)

        // Following today: the month rolls over by itself.
        today.value = LocalDate.of(2027, 1, 1)
        vm.await { it.period == DatePeriod.Month(YearMonth.of(2027, 1)) }

        // A chosen other period stays put.
        vm.previous()
        vm.previous()
        vm.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }
        today.value = LocalDate.of(2027, 1, 2)
        vm.await { it.today == LocalDate.of(2027, 1, 2) && it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }

        vm.showCurrent()
        assertTrue(vm.await { it.period == DatePeriod.Month(YearMonth.of(2027, 1)) }.isCurrentPeriod)
    }

    @Test
    fun customRange_acceptsEitherOrder_stepsByItsLength_andBackToTodayKeepsTheLength() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 5_00, category = 1, date = day(2026, 11, 25)))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.currencyCode == "EUR" }

        vm.selectCustomRange(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 21))
        val range = vm.await { it.period is DatePeriod.Custom }
        assertEquals(DatePeriod.Custom(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 30)), range.period)
        assertEquals(5_00L, range.report.totalMinor)

        vm.next()
        assertEquals(
            DatePeriod.Custom(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10)),
            vm.await { it.period.start == LocalDate.of(2026, 12, 1) }.period,
        )

        vm.showCurrent()
        assertEquals(
            DatePeriod.Custom(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 12)),
            vm.await { it.period.end == LocalDate.of(2026, 12, 12) }.period,
        )

        // Other kinds keep working; the range is kept for when Range is chosen again.
        vm.selectKind(PeriodKind.MONTH)
        vm.await { it.period is DatePeriod.Month }
        vm.selectKind(PeriodKind.CUSTOM)
        vm.await { it.period is DatePeriod.Custom }
    }

    @Test
    fun handOffFromBudgets_opensThatMonthAndCurrency() = runTest {
        accounts.insert(account("Card", "EUR"))
        val usd = accounts.insert(account("Dollars", "USD"))
        transactions.insert(expense(usd, 7_00, category = 1, date = day(2026, 11, 3)))
        val vm = viewModel(SavedStateHandle(mapOf("month" to "2026-11", "currencyCode" to "USD")))
        subscribe(vm)

        val page = vm.await { it.currencyCode == "USD" }

        assertEquals(DatePeriod.Month(YearMonth.of(2026, 11)), page.period)
        assertEquals(7_00L, page.report.totalMinor)
    }

    @Test
    fun handOffOfThisMonth_keepsFollowingToday_whileAnEarlierMonthStaysPinned() = runTest {
        accounts.insert(account("Card", "EUR"))
        val current = viewModel(SavedStateHandle(mapOf("month" to "2026-12", "currencyCode" to "EUR")))
        subscribe(current)
        current.await { it.period == DatePeriod.Month(december) }

        // Day and Week open on today, not on the 1st of the month.
        current.selectKind(PeriodKind.DAY)
        current.await { it.period == DatePeriod.Day(LocalDate.of(2026, 12, 12)) }
        current.selectKind(PeriodKind.MONTH)
        current.await { it.period == DatePeriod.Month(december) }
        // And the month rolls over with today.
        today.value = LocalDate.of(2027, 1, 1)
        current.await { it.period == DatePeriod.Month(YearMonth.of(2027, 1)) }

        val earlier = viewModel(SavedStateHandle(mapOf("month" to "2026-11", "currencyCode" to "EUR")))
        subscribe(earlier)
        earlier.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }
        earlier.selectKind(PeriodKind.DAY)
        earlier.await { it.period == DatePeriod.Day(LocalDate.of(2026, 11, 1)) }
        today.value = LocalDate.of(2027, 1, 2)
        earlier.await { it.today == LocalDate.of(2027, 1, 2) && it.period == DatePeriod.Day(LocalDate.of(2026, 11, 1)) }
    }

    @Test
    fun aDamagedHandOff_fallsBackToTheCurrentMonthAndDefaultCurrency() = runTest {
        accounts.insert(account("Card", "EUR"))
        val vm = viewModel(SavedStateHandle(mapOf("month" to "2026-13", "currencyCode" to "XYZ")))
        subscribe(vm)

        val page = vm.await { it.currencyCode != null }

        assertEquals("EUR", page.currencyCode)
        assertEquals(DatePeriod.Month(december), page.period)
    }

    @Test
    fun currencies_neverMix() = runTest {
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 2))
        transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 2)))
        transactions.insert(expense(usd, 70_00, category = 1, date = day(2026, 12, 2)))
        preferences.setDefaultCurrencyCode("EUR")
        val vm = viewModel()
        subscribe(vm)

        assertEquals(10_00L, vm.await { it.currencyCode == "EUR" && !it.report.isEmpty }.report.totalMinor)
        vm.selectCurrency("USD")
        val usdPage = vm.await { it.currencyCode == "USD" && !it.report.isEmpty }
        assertEquals(70_00L, usdPage.report.totalMinor)
        assertEquals(listOf("EUR", "USD"), usdPage.currencies)
    }

    @Test
    fun anEditedOrDeletedEntry_updatesTheTotalsLive() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 10_00, category = 1, date = day(2026, 12, 2)))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.report.totalMinor == 10_00L }

        transactions.update(transactions.getById(id)!!.copy(amountMinor = 25_00, categoryId = 2))
        val edited = vm.await { it.report.totalMinor == 25_00L }
        assertEquals(2L, edited.report.categories.single().categoryId)

        transactions.deleteById(id)
        assertTrue(vm.await { it.report.isEmpty }.report.categories.isEmpty())
    }

    @Test
    fun overBudget_isFlaggedOnlyInAMonth() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 50_00, category = 1, date = day(2026, 12, 2)))
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 40_00))
        val vm = viewModel()
        subscribe(vm)

        val month = vm.await { it.report.categories.singleOrNull()?.isOverBudget == true }
        assertTrue(month.showsBudgets)
        assertEquals(10_00L, month.report.categories.single().overBudgetMinor)

        vm.selectKind(PeriodKind.YEAR)
        val year = vm.await { it.period is DatePeriod.Year && !it.report.isEmpty }
        assertFalse(year.showsBudgets)
        assertNull(year.report.categories.single().budgetLimitMinor)
    }

    /**
     * Switching months and currencies back and forth: every state the page shows pairs its period
     * and currency with that period's and currency's own figures and budget flags. Nothing from
     * the previous selection is ever shown under the new label, not even for one emission.
     */
    @Test
    fun switchingMonthsAndCurrencies_neverShowsAnotherSelectionsFiguresOrFlags() = runTest {
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 2))
        preferences.setDefaultCurrencyCode("EUR")
        // November EUR: over budget. December EUR: under. December USD: over, other amount.
        transactions.insert(expense(eur, 90_00, category = 1, date = day(2026, 11, 10)))
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-11", currencyCode = "EUR", limitMinor = 50_00))
        transactions.insert(expense(eur, 20_00, category = 1, date = day(2026, 12, 10)))
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 50_00))
        transactions.insert(expense(usd, 70_00, category = 1, date = day(2026, 12, 10)))
        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-12", currencyCode = "USD", limitMinor = 60_00))

        val expected = mapOf(
            Triple(YearMonth.of(2026, 11), "EUR", 1L) to (90_00L to true),
            Triple(december, "EUR", 1L) to (20_00L to false),
            Triple(december, "USD", 1L) to (70_00L to true),
        )
        val vm = viewModel()
        val seen = Collections.synchronizedList(mutableListOf<SpendingPage>())
        backgroundScope.launch(mainDispatcher.dispatcher) {
            vm.uiState.collect { state -> state.page?.let(seen::add) }
        }
        vm.await { it.currencyCode == "EUR" && !it.report.isEmpty }

        repeat(3) {
            vm.previous()
            vm.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) && !it.report.isEmpty }
            vm.next()
            vm.await { it.period == DatePeriod.Month(december) && it.currencyCode == "EUR" && !it.report.isEmpty }
            vm.selectCurrency("USD")
            vm.await { it.currencyCode == "USD" && !it.report.isEmpty }
            vm.selectCurrency("EUR")
            vm.await { it.currencyCode == "EUR" && it.period == DatePeriod.Month(december) && !it.report.isEmpty }
        }

        val shown = seen.toList().filter { !it.report.isEmpty }
        assertTrue(shown.size >= 12)
        shown.forEach { page ->
            val month = (page.period as DatePeriod.Month).month
            val line = page.report.categories.single()
            val (total, over) = expected.getValue(Triple(month, page.currencyCode!!, line.categoryId))
            assertEquals("$month ${page.currencyCode}", total, line.totalMinor)
            assertEquals("$month ${page.currencyCode}", over, line.isOverBudget)
        }
    }

    @Test
    fun totalsPastLong_showTheErrorPage_andAnotherPeriodRecovers() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        val eur2 = accounts.insert(account("Cash", "EUR"))
        transactions.insert(expense(eur, Long.MAX_VALUE, category = 1, date = day(2026, 12, 2)))
        transactions.insert(expense(eur2, 1, category = 1, date = day(2026, 12, 3)))
        transactions.insert(expense(eur, 5_00, category = 1, date = day(2026, 11, 3)))
        val vm = viewModel()
        subscribe(vm)

        val error = vm.await { it.isError }
        assertTrue(error.report.isEmpty)

        vm.previous()
        val november = vm.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }
        assertFalse(november.isError)
        assertEquals(5_00L, november.report.totalMinor)
    }

    @Test
    fun export_writesWhatWasOnThePageWhenAsked_evenAfterAProcessRestart() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 12_50, category = 1, date = day(2026, 11, 3)))
        transactions.insert(expense(eur, 99_00, category = 1, date = day(2026, 12, 3)))
        val handle = SavedStateHandle()
        val asked = viewModel(handle)
        subscribe(asked)
        asked.await { it.currencyCode == "EUR" }
        asked.previous()
        asked.await { it.period == DatePeriod.Month(YearMonth.of(2026, 11)) }

        assertEquals("truckbudget-2026-11-EUR.csv", asked.requestExport())

        // The page moves on, and the picker outlives the process.
        asked.next()
        asked.await { it.period == DatePeriod.Month(december) }
        val restored = viewModel(handle)
        subscribe(restored)
        restored.await { it.period == DatePeriod.Month(december) }
        val file = temporaryFolder.newFile("out.csv")
        restored.exportTo(ApplicationProvider.getApplicationContext<Context>().contentResolver, Uri.fromFile(file))

        val done = restored.uiState.awaitValue { it.exportResult != null }
        assertEquals(SpendingExportResult.Written(1), done.exportResult)
        assertTrue(file.readText().contains("2026-11-03,Expense"))
        assertFalse(file.readText().contains("2026-12-03"))
        restored.consumeExportResult()
        restored.uiState.awaitValue { it.exportResult == null }
    }

    @Test
    fun aKindChosenAfterACustomRange_staysAroundTheRange() = runTest {
        accounts.insert(account("Card", "EUR"))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.currencyCode == "EUR" }

        vm.selectCustomRange(LocalDate.of(2024, 6, 1), LocalDate.of(2024, 6, 20))
        vm.await { it.period.kind == PeriodKind.CUSTOM }
        vm.selectKind(PeriodKind.MONTH)
        assertEquals(DatePeriod.Month(YearMonth.of(2024, 6)), vm.await { it.period.kind == PeriodKind.MONTH }.period)

        // A range that holds today leads to today's period, which follows today again.
        vm.selectCustomRange(today.value.minusDays(40), today.value.plusDays(40))
        vm.await { it.period.kind == PeriodKind.CUSTOM }
        vm.selectKind(PeriodKind.DAY)
        assertEquals(DatePeriod.Day(today.value), vm.await { it.period.kind == PeriodKind.DAY }.period)
        today.value = today.value.plusDays(1)
        vm.await { it.period == DatePeriod.Day(today.value) }
    }

    @Test
    fun theChosenPeriodAndCurrency_outliveTheProcess() = runTest {
        accounts.insert(account("Card", "EUR", createdAt = 1))
        accounts.insert(account("Dollars", "USD", createdAt = 2))
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        subscribe(vm)
        vm.await { it.currencyCode == "USD" }
        val range = DatePeriod.Custom(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 4, 9))
        vm.selectCustomRange(range.start, range.end)
        vm.selectCurrency("EUR")
        vm.await { it.period == range && it.currencyCode == "EUR" }

        val restored = viewModel(handle)
        subscribe(restored)
        restored.await { it.period == range && it.currencyCode == "EUR" }

        // One saved in a form this build cannot read falls back to the current month.
        val unreadable = viewModel(SavedStateHandle(mapOf("spending_selection" to "{}")))
        subscribe(unreadable)
        unreadable.await { it.period == DatePeriod.Month(december) }
    }

    @Test
    fun export_withoutARequest_orIntoAnUnwritablePlace_saysItFailed() = runTest {
        accounts.insert(account("Card", "EUR"))
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.currencyCode == "EUR" }

        vm.exportTo(resolver, Uri.fromFile(temporaryFolder.newFile("never.csv")))
        vm.uiState.awaitValue { it.exportResult == SpendingExportResult.Failed }
        vm.consumeExportResult()
        vm.uiState.awaitValue { it.exportResult == null }

        vm.requestExport()
        vm.exportTo(resolver, Uri.fromFile(File(temporaryFolder.root, "no/such/folder/out.csv")))
        vm.uiState.awaitValue { it.exportResult == SpendingExportResult.Failed }
    }

    @Test
    fun totalsPastLong_recoverWhenTheDataChanges() = runTest {
        val eur = accounts.insert(account("Card", "EUR"))
        val eur2 = accounts.insert(account("Cash", "EUR"))
        transactions.insert(expense(eur, Long.MAX_VALUE, category = 1, date = day(2026, 12, 2)))
        val tipOver = transactions.insert(expense(eur2, 1, category = 1, date = day(2026, 12, 3)))
        val vm = viewModel()
        subscribe(vm)
        vm.await { it.isError }

        transactions.deleteById(tipOver)

        val recovered = vm.await { !it.isError && it.report.totalMinor == Long.MAX_VALUE }
        assertEquals(DatePeriod.Month(december), recovered.period)
    }
}
