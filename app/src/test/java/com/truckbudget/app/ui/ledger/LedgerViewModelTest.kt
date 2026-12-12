package com.truckbudget.app.ui.ledger

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.ui.MainDispatcherRule
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LedgerViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var vm: LedgerViewModel

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        vm = LedgerViewModel(accounts, transactions, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun noAccounts_isTheEmptyLedger() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }

        val state = vm.uiState.awaitValue { !it.isLoading }

        assertFalse(state.hasAccounts)
        assertFalse(state.hasEntries)
    }

    @Test
    fun entries_areRuledByDay_withANetPerCurrency() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", initial = 100_00, createdAt = 1))
        val eur2 = accounts.insert(account("Savings", "EUR", createdAt = 2))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 3))
        val today = day(2026, 12, 12)
        transactions.insert(expense(eur, 12_50, today))
        transactions.insert(transfer(eur, eur2, 30_00, null, today))
        transactions.insert(transfer(eur, usd, 50_00, 54_00, today))
        transactions.insert(income(usd, 10_00, day(2026, 12, 11)))
        transactions.insert(expense(eur2, 1_00, day(2026, 12, 1)))

        val expectedCardBalance = 100_00L - 12_50 - 30_00 - 50_00
        val state = vm.uiState.awaitValue {
            it.days.size == 3 && it.accounts.size == 3 && it.accounts[0].balanceMinor == expectedCardBalance
        }

        assertEquals(listOf("Card", "Savings", "Dollars"), state.accounts.map { it.name })
        assertEquals(expectedCardBalance, state.accounts[0].balanceMinor)
        assertEquals(
            listOf(RelativeDay.TODAY, RelativeDay.YESTERDAY, RelativeDay.OTHER),
            state.days.map { it.relativeDay },
        )
        // Today: only the -12.50 expense counts; neither transfer moves the day's net.
        assertEquals(listOf(CurrencyAmount("EUR", -12_50)), state.days[0].nets)
        val fx = state.days[0].entries.single { it.isCrossCurrencyTransfer }
        assertEquals("Dollars", fx.targetAccountName)
        assertEquals(54_00L, fx.targetAmountMinor)
        assertEquals("USD", fx.targetCurrencyCode)
        val sameCurrency = state.days[0].entries.single {
            it.type == TransactionType.TRANSFER && !it.isCrossCurrencyTransfer
        }
        assertEquals(null, sameCurrency.targetAmountMinor)
        assertEquals(2026, state.currentYear)
    }

    @Test
    fun transfers_addNothingToTheDayNet_inOneCurrencyOrAcrossTwo() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", initial = 500_00, createdAt = 1))
        val eur2 = accounts.insert(account("Savings", "EUR", createdAt = 2))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 3))
        val sameCurrencyDay = day(2026, 12, 12)
        val crossCurrencyDay = day(2026, 12, 11)
        val mixedDay = day(2026, 12, 10)
        transactions.insert(transfer(eur, eur2, 150_00, null, sameCurrencyDay))
        transactions.insert(transfer(eur, usd, 200_00, 216_40, crossCurrencyDay))
        transactions.insert(income(usd, 25_00, mixedDay))
        transactions.insert(transfer(eur, usd, 40_00, 43_20, mixedDay))
        transactions.insert(transfer(eur2, eur, 10_00, null, mixedDay))

        val state = vm.uiState.awaitValue { s -> s.days.sumOf { it.entries.size } == 5 }

        assertEquals(3, state.days.size)
        assertEquals(emptyList<CurrencyAmount>(), state.days[0].nets)
        assertEquals(emptyList<CurrencyAmount>(), state.days[1].nets)
        assertEquals(listOf(CurrencyAmount("USD", 25_00)), state.days[2].nets)
    }

    @Test
    fun undoDelete_writesTheEntryBackInItsPlace() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)).copy(createdAtUtc = 1_234))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        vm.uiState.awaitValue { it.hasAccounts && !it.hasEntries }

        vm.undoDelete(deleted)

        // A lagging emission may still show the deleted row; wait for the re-inserted one.
        val state = vm.uiState.awaitValue { s -> s.days.flatMap { it.entries }.any { it.id != id } }
        val row = state.days.single().entries.single()
        assertEquals(7_00L, row.amountMinor)
        assertTrue(transactions.getById(row.id)!!.createdAtUtc == 1_234L)
    }

    private fun expense(account: Long, amount: Long, date: Long) = Transaction(
        type = TransactionType.EXPENSE,
        amountMinor = amount,
        accountId = account,
        categoryId = 1,
        dateEpochDay = date,
    )

    private fun income(account: Long, amount: Long, date: Long) = Transaction(
        type = TransactionType.INCOME,
        amountMinor = amount,
        accountId = account,
        categoryId = 15,
        dateEpochDay = date,
    )

    private fun transfer(from: Long, to: Long, amount: Long, received: Long?, date: Long) = Transaction(
        type = TransactionType.TRANSFER,
        amountMinor = amount,
        accountId = from,
        targetAccountId = to,
        targetAmountMinor = received,
        dateEpochDay = date,
    )
}
