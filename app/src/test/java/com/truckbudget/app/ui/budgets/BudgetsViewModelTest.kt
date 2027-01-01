package com.truckbudget.app.ui.budgets

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.BudgetRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.MainDispatcherRule
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BudgetsViewModelTest {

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
    private lateinit var categories: CategoryRepository
    private lateinit var vm: BudgetsViewModel

    /** "Today" as the test sets it; the production ticker moves it at local midnight. */
    private val today = MutableStateFlow(LocalDate.of(2026, 12, 12))
    private val december = YearMonth.of(2026, 12)

    @Before
    fun setUp() {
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
        categories = CategoryRepository(db)
        vm = mainDispatcher.track(BudgetsViewModel(accounts, budgets, categories, transactions, preferences, LocalDays { today }))
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        mainDispatcher.stopViewModels()
        db.close()
    }

    private fun TestScope.subscribe() {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    private suspend fun awaitState(predicate: (BudgetsUiState) -> Boolean) =
        vm.uiState.awaitValue(predicate = { !it.isLoading && predicate(it) })

    private fun budget(category: Long, limit: Long, currency: String = "EUR", month: String = "2026-12") =
        MonthlyBudget(categoryId = category, yearMonth = month, currencyCode = currency, limitMinor = limit)

    @Test
    fun noAccounts_isTheEmptyPage_withNoCurrency() = runTest {
        subscribe()

        val state = awaitState { true }

        assertFalse(state.page.hasAccounts)
        assertNull(state.page.currencyCode)
        assertEquals(december, state.page.month)
    }

    @Test
    fun budgets_carryWhatWasSpent_andOverBudgetIsFlagged() = runTest {
        subscribe()
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 120_00, category = GROCERIES, date = day(2026, 12, 3)))
        transactions.insert(expense(eur, 30_00, category = DINING, date = day(2026, 12, 4)))
        // Unbudgeted spending counts in the head's Spent, but not against Left.
        transactions.insert(expense(eur, 20_00, category = 3, date = day(2026, 12, 4)))
        // Another month: counts for nothing in December.
        transactions.insert(expense(eur, 999_00, category = GROCERIES, date = day(2026, 11, 30)))
        budgets.upsert(budget(GROCERIES, 100_00))
        budgets.upsert(budget(DINING, 50_00))

        val state = awaitState { it.page.lines.size == 2 && it.page.lines.sumOf { l -> l.spentMinor } == 150_00L }

        val groceries = state.page.lines.single { it.categoryId == GROCERIES }
        assertEquals(120_00L, groceries.spentMinor)
        assertEquals(-20_00L, groceries.remainingMinor)
        assertTrue(groceries.isOverBudget)
        val dining = state.page.lines.single { it.categoryId == DINING }
        assertEquals(20_00L, dining.remainingMinor)
        assertFalse(dining.isOverBudget)
        assertEquals(150_00L, state.page.totalBudgetedMinor)
        assertEquals(170_00L, state.page.totalSpentMinor)
        assertEquals(150_00L, state.page.budgetedSpentMinor)
        assertEquals(20_00L, state.page.unbudgetedSpentMinor)
        // 150.00 budgeted − 150.00 spent in budgeted categories: the 20.00 elsewhere is not taken.
        assertEquals(0L, state.page.totalRemainingMinor)
    }

    @Test
    fun transfersAndIncome_countNeitherAsSpent_norInTheHead() = runTest {
        subscribe()
        val eur = accounts.insert(account("Card", "EUR", initial = 1_000_00))
        val eur2 = accounts.insert(account("Savings", "EUR"))
        val usd = accounts.insert(account("Dollars", "USD"))
        transactions.insert(expense(eur, 10_00, category = GROCERIES, date = day(2026, 12, 2)))
        transactions.insert(transfer(eur, eur2, 300_00, date = day(2026, 12, 2)))
        transactions.insert(transfer(eur, usd, 100_00, targetAmount = 108_00, date = day(2026, 12, 2)))
        transactions.insert(income(eur, 2_000_00, date = day(2026, 12, 2)))
        budgets.upsert(budget(GROCERIES, 50_00))
        vm.selectCurrency("EUR")

        val state = awaitState {
            it.page.currencyCode == "EUR" && it.page.lines.isNotEmpty() && it.page.totalSpentMinor > 0
        }

        assertEquals(10_00L, state.page.lines.single().spentMinor)
        assertEquals(10_00L, state.page.totalSpentMinor)
        assertEquals(0L, state.page.unbudgetedSpentMinor)
    }

    @Test
    fun otherCurrencies_stayOutOfSpentChartAndLines() = runTest {
        subscribe()
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 2))
        transactions.insert(expense(eur, 10_00, category = GROCERIES, date = day(2026, 12, 2)))
        transactions.insert(expense(usd, 70_00, category = GROCERIES, date = day(2026, 12, 2)))
        transactions.insert(expense(usd, 5_00, category = DINING, date = day(2026, 12, 2)))
        budgets.upsert(budget(GROCERIES, 50_00, "EUR"))
        budgets.upsert(budget(GROCERIES, 60_00, "USD"))

        // The default currency setting is USD, which an account holds.
        val usdPage = awaitState { it.page.currencyCode == "USD" && it.page.lines.isNotEmpty() && it.page.totalSpentMinor == 75_00L }
        assertEquals(listOf("EUR", "USD"), usdPage.page.currencies)
        assertEquals(70_00L, usdPage.page.lines.single().spentMinor)
        assertEquals(60_00L, usdPage.page.lines.single().limitMinor)
        assertTrue(usdPage.page.lines.single().isOverBudget)
        assertEquals(75_00L, usdPage.page.totalSpentMinor)
        assertEquals(5_00L, usdPage.page.unbudgetedSpentMinor)

        vm.selectCurrency("EUR")
        val eurPage = awaitState { it.page.currencyCode == "EUR" && it.page.totalSpentMinor == 10_00L && it.page.lines.isNotEmpty() }
        assertEquals(10_00L, eurPage.page.lines.single().spentMinor)
        assertEquals(50_00L, eurPage.page.lines.single().limitMinor)
        assertEquals(10_00L, eurPage.page.totalSpentMinor)
    }

    @Test
    fun currency_defaultsToTheSetting_elseTheMostUsedAccountCurrency() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR", createdAt = 1))
        accounts.insert(account("Cash", "GBP", createdAt = 2))
        accounts.insert(account("Savings", "GBP", createdAt = 3))

        // The setting (USD) is held by no account: the most used currency wins.
        assertEquals("GBP", awaitState { it.page.currencies.size == 2 }.page.currencyCode)

        preferences.setDefaultCurrencyCode("EUR")
        assertEquals("EUR", awaitState { it.page.currencyCode == "EUR" }.page.currencyCode)
    }

    @Test
    fun archivingTheLastActiveAccountInASelectedCurrency_keepsItsBudgetAndChart() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR", createdAt = 1))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 2))
        preferences.setDefaultCurrencyCode("EUR")
        transactions.insert(expense(usd, 70_00, category = GROCERIES, date = day(2026, 12, 2)))
        budgets.upsert(budget(GROCERIES, 60_00, "USD"))
        awaitState { it.page.currencies.size == 2 }

        vm.selectCurrency("USD")
        awaitState { it.page.currencyCode == "USD" && it.page.lines.isNotEmpty() }
        accounts.archive(usd)
        // Re-select after archiving: the old implementation loses USD and cannot return to it.
        vm.selectCurrency("EUR")
        awaitState { it.page.currencyCode == "EUR" }
        vm.selectCurrency("USD")

        val state = awaitState { !it.page.canCreateBudget && it.page.currencyCode == "USD" }
        assertEquals(listOf("EUR", "USD"), state.page.currencies)
        assertEquals(70_00L, state.page.lines.single().spentMinor)
        assertEquals(70_00L, state.page.totalSpentMinor)
        vm.startCreate()
        assertNull(vm.uiState.value.editor)
    }

    @Test
    fun archivingEveryAccount_keepsHistoryReadable_butRefusesNewBudgets() = runTest {
        subscribe()
        val usd = accounts.insert(account("Dollars", "USD"))
        transactions.insert(expense(usd, 70_00, category = GROCERIES, date = day(2026, 12, 2)))
        budgets.upsert(budget(GROCERIES, 60_00, "USD"))
        awaitState { it.page.lines.isNotEmpty() }

        accounts.archive(usd)

        val state = awaitState { !it.page.canCreateBudget && it.page.hasAccounts && it.page.lines.isNotEmpty() }
        assertTrue(state.page.hasAccounts)
        assertEquals("USD", state.page.currencyCode)
        assertEquals(70_00L, state.page.lines.single().spentMinor)
        assertEquals(70_00L, state.page.totalSpentMinor)
        vm.startCreate()
        assertNull(vm.uiState.value.editor)
    }

    @Test
    fun monthNavigation_movesTheMonth_andBackToCurrentFollowsToday() = runTest {
        subscribe()
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 40_00, category = GROCERIES, date = day(2026, 11, 20)))
        budgets.upsert(budget(GROCERIES, 30_00, month = "2026-11"))
        awaitState { it.page.currencyCode == "EUR" }

        vm.previousMonth()
        val november = awaitState { it.page.month == YearMonth.of(2026, 11) && it.page.lines.isNotEmpty() }
        assertFalse(november.page.isCurrentMonth)
        assertEquals(40_00L, november.page.lines.single().spentMinor)
        assertTrue(november.page.lines.single().isOverBudget)

        vm.nextMonth()
        val back = awaitState { it.page.month == december }
        assertTrue(back.page.isCurrentMonth)
        assertTrue(back.page.lines.isEmpty())

        // Back on the current month, the page follows "today" across a month rollover.
        today.value = LocalDate.of(2027, 1, 1)
        val january = awaitState { it.page.month == YearMonth.of(2027, 1) }
        assertTrue(january.page.isCurrentMonth)
    }

    @Test
    fun aChosenOtherMonth_staysPut_whenTheMonthRollsOver() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        awaitState { it.page.currencyCode == "EUR" }

        vm.nextMonth()
        awaitState { it.page.month == YearMonth.of(2027, 1) && !it.page.isCurrentMonth }
        today.value = LocalDate.of(2027, 1, 1)
        val rolled = awaitState { it.page.isCurrentMonth }
        assertEquals(YearMonth.of(2027, 1), rolled.page.month)

        vm.showCurrentMonth()
        assertEquals(YearMonth.of(2027, 1), awaitState { it.page.isCurrentMonth }.page.month)
    }

    @Test
    fun addBudget_offersOnlyCategoriesWithoutOne_andSaves() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }

        vm.startCreate()
        val editor = awaitState { it.editor != null }.editor!!
        assertEquals("EUR", editor.currencyCode)
        assertEquals(december, editor.month)
        assertFalse(editor.categories.any { it.id == GROCERIES })
        assertTrue(editor.categories.any { it.id == DINING })
        assertFalse(editor.categories.any { it.id == SALARY })

        vm.onCategoryChange(DINING)
        vm.onLimitChange("75.5")
        vm.save()

        val saved = awaitState { it.editor == null && it.page.lines.size == 2 }
        val dining = saved.page.lines.single { it.categoryId == DINING }
        assertEquals(75_50L, dining.limitMinor)
    }

    @Test
    fun save_withoutCategory_orWithAnInvalidLimit_staysOnTheSlip() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        awaitState { it.page.currencyCode == "EUR" }
        vm.startCreate()
        awaitState { it.editor != null }

        vm.onLimitChange("12.345")
        vm.save()
        val invalid = awaitState { it.editor?.limitError != null }.editor!!
        assertEquals(LimitError.Unreadable(MoneyParseError.TOO_MANY_DECIMALS), invalid.limitError)
        assertTrue(invalid.categoryMissing)

        vm.onCategoryChange(GROCERIES)
        vm.onLimitChange("0")
        vm.save()
        assertEquals(LimitError.NotPositive, awaitState { it.editor?.limitError == LimitError.NotPositive }.editor!!.limitError)

        vm.onLimitChange("abc")
        vm.save()
        awaitState { it.editor?.limitError == LimitError.Unreadable(MoneyParseError.NOT_A_NUMBER) }
        assertEquals(0L, db.countRows("monthly_budgets"))
    }

    @Test
    fun editBudget_changesTheLimit() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }

        vm.startEdit(id)
        val editor = awaitState { it.editor != null }.editor!!
        assertEquals("100.00", editor.limitInput)
        assertEquals(GROCERIES, editor.categoryId)
        assertFalse(editor.isNew)

        vm.onLimitChange("250")
        vm.save()

        val state = awaitState { it.editor == null && it.page.lines.single().limitMinor == 250_00L }
        assertEquals(id, state.page.lines.single().id)
    }

    @Test
    fun repositoryRejection_isShownOnTheSlip_notThrown() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        awaitState { it.page.currencyCode == "EUR" }
        vm.startCreate()
        awaitState { it.editor != null }
        vm.onCategoryChange(DINING)
        vm.onLimitChange("40")
        // The category is archived while the slip is open: the repository refuses a new budget.
        categories.archive(DINING)

        vm.save()

        val state = awaitState { it.editor?.failure != null }
        assertEquals(BudgetFailure.REJECTED, state.editor!!.failure)
        assertFalse(state.editor!!.isSaving)
        assertEquals(0L, db.countRows("monthly_budgets"))
    }

    @Test
    fun editingABudgetDeletedElsewhere_closesTheSlip_withAMessage() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }
        vm.startEdit(id)
        awaitState { it.editor != null }
        budgets.delete(id)

        vm.onLimitChange("120")
        vm.save()

        val state = awaitState { it.message != null }
        assertEquals(BudgetsMessage.BudgetGone, state.message!!.message)
        assertNull(state.editor)
    }

    @Test
    fun delete_offersUndo_andUndoWritesTheBudgetBack() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }
        vm.startEdit(id)
        awaitState { it.editor != null }
        // An unsaved edit on the slip does not change what the undo brings back.
        vm.onLimitChange("1")

        vm.delete()

        val deleted = awaitState { it.editor == null && it.page.lines.isEmpty() && it.pendingUndo != null }
        val undo = deleted.pendingUndo!!
        assertEquals("Groceries", undo.categoryName)
        assertEquals(id, undo.budget.id)
        assertEquals(100_00L, undo.budget.limitMinor)

        vm.undoDelete(undo.key)

        val restored = awaitState { it.page.lines.size == 1 && it.pendingUndo == null }
        assertEquals(id, restored.page.lines.single().id)
        assertEquals(100_00L, restored.page.lines.single().limitMinor)
        assertEquals(GROCERIES, restored.page.lines.single().categoryId)
    }

    @Test
    fun undo_withANewerBudgetAtTheSameKey_refusesAndKeepsTheNewerLimit() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }
        vm.startEdit(id)
        awaitState { it.editor != null }
        vm.delete()
        val undo = awaitState { it.pendingUndo != null }.pendingUndo!!
        val newerId = budgets.upsert(budget(GROCERIES, 250_00))
        awaitState { it.page.lines.firstOrNull()?.limitMinor == 250_00L }

        vm.undoDelete(undo.key)

        val state = awaitState { it.message != null }
        assertEquals(BudgetsMessage.RestoreFailed, state.message!!.message)
        assertEquals(newerId, state.page.lines.single().id)
        assertEquals(250_00L, state.page.lines.single().limitMinor)
        assertEquals(1L, db.countRows("monthly_budgets"))
    }

    @Test
    fun undo_refusedByTheRepository_becomesAMessage() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(DINING, 100_00))
        awaitState { it.page.lines.size == 1 }
        vm.startEdit(id)
        awaitState { it.editor != null }
        vm.delete()
        val undo = awaitState { it.pendingUndo != null }.pendingUndo!!
        categories.archive(DINING)

        vm.undoDelete(undo.key)

        val state = awaitState { it.message != null }
        assertEquals(BudgetsMessage.RestoreFailed, state.message!!.message)
        vm.consumeMessage(state.message!!.key)
        assertNull(awaitState { it.message == null }.message)
        assertEquals(0L, db.countRows("monthly_budgets"))
    }

    @Test
    fun dismissedUndo_leavesTheBudgetDeleted() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        val id = budgets.upsert(budget(GROCERIES, 100_00))
        awaitState { it.page.lines.size == 1 }
        vm.startEdit(id)
        awaitState { it.editor != null }
        vm.delete()
        val undo = awaitState { it.pendingUndo != null }.pendingUndo!!

        vm.dismissUndo(undo.key)

        assertNull(awaitState { it.pendingUndo == null }.pendingUndo)
        assertEquals(0L, db.countRows("monthly_budgets"))
    }

    @Test
    fun dismissingTheSlip_dropsTheEditor() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        awaitState { it.page.currencyCode == "EUR" }
        vm.startCreate()
        assertNotNull(awaitState { it.editor != null }.editor)

        vm.dismissEditor()

        assertNull(awaitState { it.editor == null }.editor)
    }

    @Test
    fun left_isBudgetedMinusSpentInBudgetedCategories_andOverWhenThoseOverspend() = runTest {
        subscribe()
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 80_00, category = GROCERIES, date = day(2026, 12, 3)))
        // A large unbudgeted expense: before, it turned Left into Over on its own.
        transactions.insert(expense(eur, 500_00, category = 3, date = day(2026, 12, 3)))
        budgets.upsert(budget(GROCERIES, 100_00))

        val left = awaitState { it.page.lines.size == 1 && it.page.totalSpentMinor == 580_00L }
        assertEquals(20_00L, left.page.totalRemainingMinor)
        assertEquals(500_00L, left.page.unbudgetedSpentMinor)

        transactions.insert(expense(eur, 50_00, category = GROCERIES, date = day(2026, 12, 4)))
        val over = awaitState { it.page.budgetedSpentMinor == 130_00L }
        assertEquals(-30_00L, over.page.totalRemainingMinor)
    }

    @Test
    fun copyPreviousMonth_offersOnlyActiveUncoveredLimits_andCopiesThem() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        budgets.upsert(budget(GROCERIES, 100_00, month = "2026-11"))
        budgets.upsert(budget(DINING, 50_00, month = "2026-11"))
        budgets.upsert(budget(3L, 70_00, month = "2026-11"))
        // Another currency: never offered on the EUR page.
        budgets.upsert(budget(4L, 10_00, currency = "USD", month = "2026-11"))
        categories.archive(3L)

        val offer = awaitState { it.page.copyableFromPreviousMonth == 2 }
        assertTrue(offer.page.lines.isEmpty())

        vm.copyPreviousMonth()

        val copied = awaitState { it.page.lines.size == 2 }
        assertEquals(
            listOf(GROCERIES to 100_00L, DINING to 50_00L),
            copied.page.lines.map { it.categoryId to it.limitMinor },
        )
        assertEquals(0, copied.page.copyableFromPreviousMonth)
        // November is untouched.
        assertEquals(3, db.monthlyBudgetDao().getForMonth("2026-11", "EUR").size)
    }

    @Test
    fun copyPreviousMonth_neverOverwritesALimitAlreadySet() = runTest {
        subscribe()
        accounts.insert(account("Card", "EUR"))
        budgets.upsert(budget(GROCERIES, 100_00, month = "2026-11"))
        budgets.upsert(budget(DINING, 50_00, month = "2026-11"))
        budgets.upsert(budget(GROCERIES, 999_00))

        val offer = awaitState { it.page.lines.size == 1 }
        assertEquals(1, offer.page.copyableFromPreviousMonth)

        // The repository skips the taken key even when asked directly.
        assertEquals(1, budgets.copyFromPreviousMonth("2026-12", "EUR"))

        val state = awaitState { it.page.lines.size == 2 }
        assertEquals(999_00L, state.page.lines.single { it.categoryId == GROCERIES }.limitMinor)
        assertEquals(50_00L, state.page.lines.single { it.categoryId == DINING }.limitMinor)
    }

    private companion object {
        const val GROCERIES = 1L
        const val DINING = 2L
        const val SALARY = 15L
    }
}
