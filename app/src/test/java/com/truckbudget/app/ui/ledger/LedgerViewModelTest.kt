package com.truckbudget.app.ui.ledger

import androidx.lifecycle.SavedStateHandle
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.RepeatFrequency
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
    private lateinit var recurring: RecurringRepository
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
        recurring = RecurringRepository(db, transactions)
        vm = viewModel()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        mainDispatcher.track(LedgerViewModel(handle, accounts, transactions, recurring, LocalDays { today }, notices, Dispatchers.Default))

    @After
    fun tearDown() {
        mainDispatcher.stopViewModels()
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
    fun aRepeatingEntry_waitsUntilItsDay_andWritingItInMovesItOn() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", initial = 100_00))
        recurring.insertRepeating(expense(eur, 10_00, day(2026, 12, 6)).copy(note = "Gym"), RepeatFrequency.WEEKLY)

        val waiting = vm.uiState.awaitValue { it.repeating.size == 1 }
        assertTrue(waiting.due.isEmpty())
        today.value = LocalDate.of(2026, 12, 13)
        val due = vm.uiState.awaitValue { it.due.size == 1 }.due.single()
        assertEquals("Gym", due.entry.note)
        assertEquals(day(2026, 12, 13), due.nextEpochDay)

        // The due line gives way to an open search.
        vm.openSearch()
        vm.uiState.awaitValue { it.search != null && it.due.isEmpty() && it.repeating.size == 1 }
        vm.closeSearch()
        vm.uiState.awaitValue { it.search == null && it.due.size == 1 }

        vm.writeDue(due.id, due.nextEpochDay)
        vm.writeDue(due.id, due.nextEpochDay)
        mainDispatcher.stopViewModels()

        assertEquals(listOf(day(2026, 12, 13), day(2026, 12, 6)), feed().map { it.dateEpochDay })
        assertEquals(day(2026, 12, 20), recurring.observeAll().first().single().rule.nextEpochDay)
    }

    @Test
    fun aDueEntryThatIsRefused_saysWhy_andCanBeSkippedOrStopped() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        accounts.insert(account("Cash", "EUR", createdAt = 2))
        recurring.insertRepeating(expense(eur, 10_00, day(2026, 12, 1)), RepeatFrequency.WEEKLY)
        accounts.archive(eur)
        val due = vm.uiState.awaitValue { it.due.size == 1 && it.accounts.size == 1 }.due.single()

        vm.writeDue(due.id, due.nextEpochDay)
        val message = vm.uiState.awaitValue { it.message != null }.message!!
        assertEquals(LedgerMessage.WriteInFailed(ValidationReason.ACCOUNT_ARCHIVED), message.message)

        vm.skipDue(due.id, due.nextEpochDay)
        vm.uiState.awaitValue { it.due.isEmpty() && it.repeating.single().nextEpochDay == day(2026, 12, 15) }
        vm.stopRepeating(due.id)
        vm.uiState.awaitValue { it.repeating.isEmpty() }
        assertEquals(1, feed().size)
    }

    @Test
    fun writingInAndSkipping_canBeTakenBack_andOnlyTheLatestIsOffered() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        recurring.insertRepeating(expense(eur, 10_00, day(2026, 11, 28)), RepeatFrequency.WEEKLY)
        val due = vm.uiState.awaitValue { it.due.size == 1 }.due.single()
        assertEquals(2, due.datesWaiting)

        vm.writeDue(due.id, day(2026, 12, 5))
        val written = vm.uiState.awaitValue { it.dueUndo != null && it.due.single().nextEpochDay == day(2026, 12, 12) }.dueUndo!!
        assertEquals("Groceries", written.categoryName)
        assertEquals(day(2026, 12, 5), written.written!!.dateEpochDay)

        vm.skipDue(due.id, day(2026, 12, 12))
        val skipped = vm.uiState.awaitValue { it.dueUndo != null && it.dueUndo != written && it.due.isEmpty() }.dueUndo!!
        assertNull(skipped.written)

        // The replaced offer does nothing; the latest one brings its date back.
        vm.undoDue(written.key)
        vm.undoDue(skipped.key)
        val back = vm.uiState.awaitValue { it.dueUndo == null && it.due.size == 1 }
        assertEquals(day(2026, 12, 12), back.due.single().nextEpochDay)
        assertNull(back.message)
        assertEquals(2, feed().size)
    }

    @Test
    fun undoingAWriteIn_deletesItsEntry_andStoppingEndsTheOffer() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        recurring.insertRepeating(expense(eur, 10_00, day(2026, 12, 5)), RepeatFrequency.WEEKLY)
        val due = vm.uiState.awaitValue { it.due.size == 1 }.due.single()

        vm.writeDue(due.id, due.nextEpochDay)
        vm.undoDue(vm.uiState.awaitValue { it.dueUndo != null }.dueUndo!!.key)
        vm.uiState.awaitValue { it.dueUndo == null && it.due.size == 1 }
        assertEquals(1, feed().size)

        vm.skipDue(due.id, due.nextEpochDay)
        vm.uiState.awaitValue { it.dueUndo != null }
        vm.stopRepeating(due.id)
        vm.uiState.awaitValue { it.dueUndo == null && it.repeating.isEmpty() }
    }

    @Test
    fun undoingAWriteIn_whoseEntryWasDeleted_alsoEndsThatDeletesOffer() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR"))
        recurring.insertRepeating(expense(eur, 10_00, day(2026, 12, 5)), RepeatFrequency.WEEKLY)
        val due = vm.uiState.awaitValue { it.due.size == 1 }.due.single()
        vm.writeDue(due.id, due.nextEpochDay)
        val offer = vm.uiState.awaitValue { it.dueUndo != null }.dueUndo!!
        transactions.deleteById(offer.written!!.id)
        notices.offerUndo(offer.written!!)
        vm.uiState.awaitValue { it.undo != null }

        vm.undoDue(offer.key)
        vm.uiState.awaitValue { it.dueUndo == null && it.due.size == 1 && it.undo == null }

        // Restoring it as well would leave it in the ledger and due at the same time.
        assertEquals(1, feed().size)
    }

    private suspend fun feed() = transactions.observeFeed().first().map { it.transaction }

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

    @Test
    fun search_narrowsTheDays_keepsTheLedgerKnown_andClosesToTheWholeLedger() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        val usd = accounts.insert(account("Dollars", "USD", createdAt = 2))
        accounts.insert(account("Unused", "EUR", createdAt = 3))
        transactions.insert(expense(eur, 12_50, day(2026, 12, 12)).copy(note = "Bakery"))
        transactions.insert(expense(eur, 40_00, day(2026, 12, 12)))
        transactions.insert(income(usd, 90_00, day(2026, 12, 11)))
        assertNull(vm.uiState.awaitValue { it.days.size == 2 }.search)

        vm.openSearch()
        val open = vm.uiState.awaitValue { it.search != null }
        assertEquals(3, open.search!!.resultCount)
        // Only what the entries use can be chosen.
        assertEquals(listOf("Card", "Dollars"), open.search.accounts.map { it.name })
        assertEquals(setOf(1L, 15L), open.search.categories.map { it.id }.toSet())

        vm.updateSearch { it.copy(query = "bakery") }
        val found = vm.uiState.awaitValue { it.search?.resultCount == 1 }
        assertEquals("Bakery", found.days.single().entries.single().note)
        // The day's net is that of the entries shown.
        assertEquals(listOf(CurrencyAmount("EUR", -12_50)), found.days.single().nets)

        vm.updateSearch { LedgerSearchForm(minInput = "50", maxInput = "20") }
        val between = vm.uiState.awaitValue { it.search?.form?.maxInput == "20" }
        assertEquals(listOf(40_00L), between.days.flatMap { it.entries }.map { it.amountMinor })

        vm.updateSearch { LedgerSearchForm(query = "nothing like it") }
        val none = vm.uiState.awaitValue { it.search?.resultCount == 0 }
        assertFalse(none.hasEntries)

        vm.closeSearch()
        assertEquals(2, vm.uiState.awaitValue { it.search == null }.days.size)
    }

    @Test
    fun aFilterWhoseLastEntryIsDeleted_stopsHidingTheOthers_andCountsAgainAfterUndo() = runTest {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val eur = accounts.insert(account("Card", "EUR", createdAt = 1))
        val eur2 = accounts.insert(account("Cash", "EUR", createdAt = 2))
        transactions.insert(expense(eur, 1_00, day(2026, 12, 12)))
        val only = transactions.insert(expense(eur2, 2_00, day(2026, 12, 12)))
        vm.openSearch()
        vm.updateSearch { it.copy(accountIds = setOf(eur2)) }
        vm.uiState.awaitValue { it.search?.resultCount == 1 && it.search.form.filterCount == 1 }

        val deleted = transactions.getById(only)!!
        transactions.deleteById(only)
        val without = vm.uiState.awaitValue { it.search?.accounts?.size == 1 }.search!!
        assertEquals(0, without.form.filterCount)
        assertEquals(1, without.resultCount)

        transactions.restoreDeleted(deleted)
        val back = vm.uiState.awaitValue { it.search?.accounts?.size == 2 }.search!!
        assertEquals(setOf(eur2), back.form.accountIds)
        assertEquals(1, back.resultCount)
    }

    @Test
    fun anOpenSearch_isSavedWithThePage() = runTest {
        val handle = SavedStateHandle()
        val form = LedgerSearchForm(
            query = "õun",
            types = setOf(TransactionType.EXPENSE),
            startEpochDay = day(2026, 12, 1),
            endEpochDay = day(2026, 12, 5),
        )
        viewModel(handle).apply {
            openSearch()
            updateSearch { form }
        }

        val restored = viewModel(handle)
        backgroundScope.launch(mainDispatcher.dispatcher) { restored.uiState.collect {} }

        val search = restored.uiState.awaitValue { it.search != null }.search!!
        assertEquals(form, search.form)
        assertEquals(LocalDate.of(2026, 12, 1), search.form.dates?.start)
    }

    @Test
    fun searchForm_countsItsFilters_andIgnoresAnAmountItCannotRead() {
        val form = LedgerSearchForm(query = "x", types = setOf(TransactionType.EXPENSE), minInput = "1,000")

        assertTrue(form.isMinInvalid)
        assertNull(form.filter.minAmount)
        assertEquals(1, form.filterCount)
        assertEquals(2, form.copy(minInput = "10").filterCount)
        assertTrue(LedgerSearchForm().isBlank)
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
