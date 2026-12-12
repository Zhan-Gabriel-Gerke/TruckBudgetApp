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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

    private val notices = LedgerNotices()

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        vm = LedgerViewModel(accounts, transactions, LocalDays { today }, notices)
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

    /** Inserts and deletes an expense, queuing its undo offer as the slip does. */
    private suspend fun deleteExpense(account: Long, amount: Long): Transaction {
        val id = transactions.insert(expense(account, amount, day(2026, 12, 12)))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        notices.offerUndo(deleted)
        return deleted
    }

    @Test
    fun undoDelete_writesTheEntryBackWithItsIdAndPlace() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)).copy(createdAtUtc = 1_234))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        notices.offerUndo(deleted)
        val offer = vm.uiState.awaitValue { it.undo != null && !it.hasEntries }.undo!!
        assertEquals(deleted, offer.transaction)

        vm.undoDelete(offer.key)

        val state = vm.uiState.awaitValue { it.hasEntries }
        assertEquals(id, state.days.single().entries.single().id)
        assertEquals(deleted, transactions.getById(id))
        assertNull(state.undo)
        assertNull(state.message)
    }

    @Test
    fun twoDeletes_queueTwoOffers_andBothCanBeUndone() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val a = deleteExpense(eur, 1_00)
        val b = deleteExpense(eur, 2_00)

        val first = vm.uiState.awaitValue { it.undo != null && it.queuedUndos == 1 }
        assertEquals(a, first.undo!!.transaction)
        vm.undoDelete(first.undo!!.key)

        val second = vm.uiState.awaitValue { it.undo?.transaction == b }
        assertEquals(0, second.queuedUndos)
        vm.undoDelete(second.undo!!.key)

        val state = vm.uiState.awaitValue { s -> s.days.sumOf { it.entries.size } == 2 }
        assertEquals(setOf(a.id, b.id), state.days.flatMap { it.entries }.map { it.id }.toSet())
        assertNull(state.undo)
    }

    @Test
    fun queuedOffers_surviveLeavingTheScreen_untilEachIsTakenOrLetGo() = runTest {
        val screen = backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val a = deleteExpense(eur, 1_00)
        val b = deleteExpense(eur, 2_00)
        vm.uiState.awaitValue { it.undo != null && it.queuedUndos == 1 }

        // Another tab: the ledger screen stops collecting, longer than the sharing timeout.
        screen.cancel()
        advanceTimeBy(10_000)
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }

        val back = vm.uiState.awaitValue { !it.isLoading }
        assertEquals(a, back.undo!!.transaction)
        assertEquals(1, back.queuedUndos)
        vm.dismissUndo(back.undo!!.key)
        val next = vm.uiState.awaitValue { it.undo?.transaction == b }
        vm.dismissUndo(next.undo!!.key)
        assertNull(vm.uiState.awaitValue { it.undo == null }.undo)
        assertTrue(transactions.observeFeed().first().isEmpty())
    }

    @Test
    fun undo_ofAnEntryOnAnAccountArchivedSince_succeeds() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val deleted = deleteExpense(eur, 7_00)
        accounts.archive(eur)
        val offer = vm.uiState.awaitValue { it.undo != null }.undo!!

        vm.undoDelete(offer.key)

        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (transactions.getById(deleted.id) == null) delay(10) }
        }
        assertEquals(deleted, transactions.getById(deleted.id))
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun aRefusedUndo_saysWhy_andLeavesTheEntryDeleted() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)))
        val deleted = transactions.getById(id)!!
        transactions.deleteById(id)
        // Archived references the row had always pass on restore; only a rule that the row
        // itself breaks refuses it. An expense on an income category is one.
        notices.offerUndo(deleted.copy(categoryId = 15))
        val offer = vm.uiState.awaitValue { it.undo != null }.undo!!

        vm.undoDelete(offer.key)

        val state = vm.uiState.awaitValue { it.message != null }
        val message = state.message!!.message as LedgerMessage.RestoreFailed
        assertEquals(ValidationReason.CATEGORY_TYPE_MISMATCH, message.reason)
        assertEquals(R.string.entry_restore_failed, message.reason.restoreFailedRes)
        assertNull(state.undo)
        assertTrue(transactions.observeFeed().first().isEmpty())
        vm.consumeMessage(state.message!!.key)
        assertNull(vm.uiState.awaitValue { it.message == null }.message)
    }

    @Test
    fun twoEqualMessages_areBothDelivered_inOrder() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        notices.post(LedgerMessage.DeleteFailed)
        notices.post(LedgerMessage.DeleteFailed)
        notices.post(LedgerMessage.RestoreFailed(null))

        val delivered = mutableListOf<QueuedMessage>()
        repeat(3) {
            val queued = vm.uiState.awaitValue { s ->
                val next = s.message
                next != null && delivered.none { it.key == next.key }
            }.message!!
            delivered += queued
            vm.consumeMessage(queued.key)
        }

        assertEquals(
            listOf(LedgerMessage.DeleteFailed, LedgerMessage.DeleteFailed, LedgerMessage.RestoreFailed(null)),
            delivered.map { it.message },
        )
        assertEquals(3, delivered.map { it.key }.toSet().size)
        assertNull(vm.uiState.awaitValue { it.message == null }.message)
    }

    @Test
    fun undoingAnEntryThatIsAlreadyBack_saysTheRestoreFailed() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        val id = transactions.insert(expense(eur, 7_00, day(2026, 12, 12)))
        // An offer for a row that is still stored: restoreDeleted refuses the duplicate id.
        notices.offerUndo(transactions.getById(id)!!)
        val offer = vm.uiState.awaitValue { it.undo != null }.undo!!

        vm.undoDelete(offer.key)

        val state = vm.uiState.awaitValue { it.message != null }
        assertEquals(LedgerMessage.RestoreFailed(null), state.message!!.message)
        assertEquals(1, transactions.observeFeed().first().size)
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
