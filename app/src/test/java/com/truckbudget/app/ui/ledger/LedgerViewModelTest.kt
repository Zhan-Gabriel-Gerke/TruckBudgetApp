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
import com.truckbudget.app.R
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.ui.MainDispatcherRule
import com.truckbudget.app.ui.common.restoreFailedRes
import java.time.LocalDate
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    /** "Today" as the test sets it; the production ticker moves it at local midnight. */
    private val today = MutableStateFlow(LocalDate.of(2026, 12, 12))

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        vm = LedgerViewModel(accounts, transactions, LocalDays { today })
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
        vm.onEntryDeleted(deleted)
        assertEquals(deleted, vm.uiState.awaitValue { it.pendingUndo != null }.pendingUndo)

        vm.undoDelete()

        // A lagging emission may still show the deleted row; wait for the re-inserted one.
        val state = vm.uiState.awaitValue { s -> s.days.flatMap { it.entries }.any { it.id != id } }
        val row = state.days.single().entries.single()
        assertEquals(7_00L, row.amountMinor)
        assertTrue(transactions.getById(row.id)!!.createdAtUtc == 1_234L)
        assertNull(state.pendingUndo)
        assertNull(state.message)
    }

    @Test
    fun theUndoOffer_survivesLeavingTheScreen_untilItIsTakenOrLetGo() = runTest {
        val screen = backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        vm.onEntryDeleted(deleted)
        vm.uiState.awaitValue { it.pendingUndo != null }

        // Another tab: the ledger screen stops collecting, longer than the sharing timeout.
        screen.cancel()
        advanceTimeBy(10_000)
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }

        assertEquals(deleted, vm.uiState.awaitValue { !it.isLoading }.pendingUndo)
        vm.dismissUndo()
        assertNull(vm.uiState.awaitValue { it.pendingUndo == null }.pendingUndo)
        vm.undoDelete()
        assertEquals(0L, transactions.observeFeed().first().size.toLong())
    }

    @Test
    fun aRefusedUndo_saysWhy_andLeavesTheEntryDeleted() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        accounts.archive(eur)
        vm.onEntryDeleted(deleted)

        vm.undoDelete()

        val state = vm.uiState.awaitValue { it.message != null }
        val message = state.message as LedgerMessage.RestoreFailed
        assertEquals(ValidationReason.ACCOUNT_ARCHIVED, message.reason)
        assertEquals(R.string.entry_restore_failed_account_archived, message.reason.restoreFailedRes)
        assertNull(state.pendingUndo)
        assertTrue(transactions.observeFeed().first().isEmpty())
        vm.consumeMessage()
        assertNull(vm.uiState.awaitValue { it.message == null }.message)
    }

    @Test
    fun restoreFailedMessages_nameTheArchivedReference_orFallBack() {
        assertEquals(
            R.string.entry_restore_failed_account_archived,
            ValidationReason.TARGET_ACCOUNT_ARCHIVED.restoreFailedRes,
        )
        assertEquals(
            R.string.entry_restore_failed_category_archived,
            ValidationReason.CATEGORY_ARCHIVED.restoreFailedRes,
        )
        assertEquals(R.string.entry_restore_failed, ValidationReason.AMOUNT_NOT_POSITIVE.restoreFailedRes)
        assertEquals(R.string.entry_restore_failed, (null as ValidationReason?).restoreFailedRes)
    }

    @Test
    fun aNewDay_movesTheRelativeDayHeads_andTheCurrentYear() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(eur, 7_00, day(2026, 12, 12)))
        assertEquals(
            RelativeDay.TODAY,
            vm.uiState.awaitValue { it.hasEntries }.days.single().relativeDay,
        )

        today.value = LocalDate.of(2026, 12, 13)
        val nextDay = vm.uiState.awaitValue { it.days.singleOrNull()?.relativeDay == RelativeDay.YESTERDAY }
        assertEquals(2026, nextDay.currentYear)

        today.value = LocalDate.of(2027, 1, 1)
        val newYear = vm.uiState.awaitValue { it.currentYear == 2027 }
        assertEquals(RelativeDay.OTHER, newYear.days.single().relativeDay)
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
