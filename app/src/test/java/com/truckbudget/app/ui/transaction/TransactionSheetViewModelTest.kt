package com.truckbudget.app.ui.transaction

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.ui.MainDispatcherRule
import com.truckbudget.app.ui.common.messageRes
import com.truckbudget.app.ui.ledger.LedgerMessage
import com.truckbudget.app.ui.ledger.LedgerNotices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The slip's view model over the real repositories and an in-memory database. */
@RunWith(RobolectricTestRunner::class)
class TransactionSheetViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var categories: CategoryRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var recurring: RecurringRepository
    private lateinit var vm: TransactionSheetViewModel
    private val notices = LedgerNotices()

    private var eur = 0L
    private var eur2 = 0L
    private var usd = 0L
    private var jpy = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        categories = CategoryRepository(db)
        transactions = TransactionRepository(db, clock)
        recurring = RecurringRepository(db, transactions)
        eur = accounts.insert(account("Euro card", "EUR", createdAt = 1))
        eur2 = accounts.insert(account("Euro cash", "EUR", createdAt = 2))
        usd = accounts.insert(account("Dollar card", "USD", createdAt = 3))
        jpy = accounts.insert(account("Yen cash", "JPY", createdAt = 4))
        vm = mainDispatcher.track(TransactionSheetViewModel(accounts, categories, transactions, recurring, clock, notices))
    }

    @After
    fun tearDown() {
        mainDispatcher.stopViewModels()
        db.close()
    }

    /** Keeps the `WhileSubscribed` state hot, as the screen does. */
    private fun TestScope.subscribe() {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    private suspend fun awaitState(predicate: (TransactionSheetUiState) -> Boolean) =
        vm.uiState.awaitValue(predicate = predicate)

    private suspend fun openNew(): TransactionSheetUiState {
        vm.openNew()
        return awaitState { it.isOpen && it.accounts.size == 4 && it.categories.isNotEmpty() }
    }

    private suspend fun storedFeed() = transactions.observeFeed().first()

    // region opening

    @Test
    fun openNew_isDatedTodayOnTheFirstActiveAccount() = runTest {
        subscribe()
        val state = openNew()

        assertEquals(day(2026, 12, 12), state.dateEpochDay)
        assertEquals(eur, state.accountId)
        assertEquals(EntryMode.EXPENSE, state.mode)
        assertFalse(state.isEditing)
        assertTrue(state.categories.all { it.id in 1L..14L })
    }

    // endregion

    // region parse errors

    @Test
    fun invalidAmounts_surfaceTheirParseError_andWriteNothing() = runTest {
        subscribe()
        openNew()
        vm.onCategoryChange(GROCERIES)

        val cases = listOf(
            "" to MoneyParseError.EMPTY,
            "twelve" to MoneyParseError.NOT_A_NUMBER,
            "1,234.50" to MoneyParseError.NOT_A_NUMBER,
            "12.345" to MoneyParseError.TOO_MANY_DECIMALS,
            "99999999999999999999" to MoneyParseError.OUT_OF_RANGE,
        )
        cases.forEach { (input, expected) ->
            vm.onAmountChange(input)
            vm.save()
            val state = awaitState { it.amountError != null }
            assertEquals("input '$input'", expected, state.amountError)
            assertNull(state.outcome)
        }
        assertEquals(0L, db.countRows("transactions"))
    }

    @Test
    fun amount_isParsedInTheSourceAccountsCurrency() = runTest {
        subscribe()
        openNew()
        vm.onAccountChange(jpy)
        vm.onCategoryChange(GROCERIES)
        vm.onAmountChange("12.5")

        vm.save()

        assertEquals(MoneyParseError.TOO_MANY_DECIMALS, awaitState { it.amountError != null }.amountError)
    }

    @Test
    fun editingTheAmount_clearsItsError() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("abc")
        vm.save()
        awaitState { it.amountError != null }

        vm.onAmountChange("12")

        assertNull(awaitState { it.amountInput == "12" }.amountError)
    }

    // endregion

    // region mode switching

    @Test
    fun switchingMode_clearsTheFieldsThatNoLongerApply() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("10")
        vm.onCategoryChange(GROCERIES)
        vm.onNoteChange("kept")

        vm.onModeChange(EntryMode.INCOME)
        val income = awaitState { it.mode == EntryMode.INCOME && it.categories.isNotEmpty() }
        assertNull(income.categoryId)
        assertTrue(income.categories.all { it.id in 15L..20L })
        assertEquals("10", income.amountInput)
        assertEquals(eur, income.accountId)
        assertEquals("kept", income.note)

        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(usd)
        vm.onTargetAmountChange("11")
        val transfer = awaitState { it.mode == EntryMode.TRANSFER && it.targetAccountId == usd }
        assertTrue(transfer.categories.isEmpty())
        assertTrue(transfer.needsTargetAmount)

        vm.onModeChange(EntryMode.EXPENSE)
        val expense = awaitState { it.mode == EntryMode.EXPENSE && it.categories.isNotEmpty() }
        assertNull(expense.targetAccountId)
        assertEquals("", expense.targetAmountInput)
        assertFalse(expense.needsTargetAmount)
        assertEquals("10", expense.amountInput)
    }

    @Test
    fun choosingTheTargetAsSource_dropsTheTarget() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(usd)

        vm.onAccountChange(usd)

        val state = awaitState { it.accountId == usd }
        assertNull(state.targetAccountId)
        assertTrue(state.targetAccounts.none { it.id == usd })
    }

    // endregion

    // region transfers

    @Test
    fun transferBetweenCurrencies_requiresTheAmountReceived() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(usd)
        vm.onAmountChange("100")

        vm.save()
        val missing = awaitState { it.targetAmountError != null }
        assertTrue(missing.needsTargetAmount)
        assertEquals(MoneyParseError.EMPTY, missing.targetAmountError)
        assertEquals(0L, db.countRows("transactions"))

        vm.onTargetAmountChange("108.50")
        vm.save()
        val saved = awaitState { it.outcome != null }.outcome as SlipOutcome.Saved

        val stored = transactions.getById(saved.transactionId)!!
        assertEquals(TransactionType.TRANSFER, stored.type)
        assertEquals(100_00L, stored.amountMinor)
        assertEquals(usd, stored.targetAccountId)
        assertEquals(108_50L, stored.targetAmountMinor)
        assertNull(stored.categoryId)
    }

    @Test
    fun amountReceived_isParsedInTheTargetCurrency() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(jpy)
        vm.onAmountChange("100")
        vm.onTargetAmountChange("16000.5")

        vm.save()

        assertEquals(
            MoneyParseError.TOO_MANY_DECIMALS,
            awaitState { it.targetAmountError != null }.targetAmountError,
        )
    }

    @Test
    fun sameCurrencyTransfer_sendsNoTargetAmount() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(eur2)
        vm.onAmountChange("25")

        val ready = awaitState { it.targetAccountId == eur2 }
        assertFalse(ready.needsTargetAmount)
        vm.save()
        val saved = awaitState { it.outcome != null }.outcome as SlipOutcome.Saved

        val stored = transactions.getById(saved.transactionId)!!
        assertEquals(eur2, stored.targetAccountId)
        assertNull(stored.targetAmountMinor)
        assertEquals(25_00L, stored.amountMinor)
    }

    // endregion

    // region save and update

    @Test
    fun save_insertsTheEntry() = runTest {
        subscribe()
        openNew()
        vm.onCategoryChange(GROCERIES)
        vm.onAmountChange("42.8")
        vm.onNoteChange("  weekly shop  ")
        vm.onDateChange(day(2026, 12, 10))

        vm.save()
        val outcome = awaitState { it.outcome != null }.outcome as SlipOutcome.Saved

        assertTrue(outcome.isNew)
        val stored = transactions.getById(outcome.transactionId)!!
        assertEquals(TransactionType.EXPENSE, stored.type)
        assertEquals(42_80L, stored.amountMinor)
        assertEquals(eur, stored.accountId)
        assertEquals(GROCERIES, stored.categoryId)
        assertEquals(day(2026, 12, 10), stored.dateEpochDay)
        assertEquals("weekly shop", stored.note)

        vm.consumeOutcome()
        val closed = awaitState { it.outcome == null }
        assertFalse(closed.isOpen)
    }

    @Test
    fun edit_loadsTheEntry_andUpdateKeepsItsData() = runTest {
        subscribe()
        val id = transactions.insert(
            Transaction(
                type = TransactionType.EXPENSE,
                amountMinor = 12_50,
                accountId = eur,
                categoryId = GROCERIES,
                dateEpochDay = day(2026, 12, 1),
                note = "first",
                createdAtUtc = 5_000,
            ),
        )

        vm.openEdit(id)
        val loaded = awaitState { it.isOpen && !it.isLoading && it.editingId == id && it.categories.isNotEmpty() }
        assertTrue(loaded.isEditing)
        assertEquals("12.50", loaded.amountInput)
        assertEquals(GROCERIES, loaded.categoryId)
        assertEquals(eur, loaded.accountId)
        assertEquals("first", loaded.note)
        assertEquals(day(2026, 12, 1), loaded.dateEpochDay)

        vm.onNoteChange("second")
        vm.save()
        val outcome = awaitState { it.outcome != null }.outcome as SlipOutcome.Saved

        assertFalse(outcome.isNew)
        assertEquals(id, outcome.transactionId)
        val stored = transactions.getById(id)!!
        assertEquals("second", stored.note)
        assertEquals(12_50L, stored.amountMinor)
        assertEquals(GROCERIES, stored.categoryId)
        assertEquals(day(2026, 12, 1), stored.dateEpochDay)
        assertEquals(5_000L, stored.createdAtUtc)
        assertEquals(1L, db.countRows("transactions"))
    }

    @Test
    fun edit_ofCrossCurrencyTransfer_loadsTheAmountReceived() = runTest {
        subscribe()
        val id = transactions.insert(
            Transaction(
                type = TransactionType.TRANSFER,
                amountMinor = 100_00,
                accountId = eur,
                targetAccountId = jpy,
                targetAmountMinor = 16_250,
                dateEpochDay = day(2026, 12, 1),
            ),
        )

        vm.openEdit(id)
        val loaded = awaitState { it.editingId == id && !it.isLoading && it.targetAccounts.isNotEmpty() }

        assertEquals(EntryMode.TRANSFER, loaded.mode)
        assertEquals("100.00", loaded.amountInput)
        assertEquals("16250", loaded.targetAmountInput)
        assertTrue(loaded.needsTargetAmount)
    }

    @Test
    fun delete_removesTheEntry_andHandsItBackForUndo() = runTest {
        subscribe()
        val id = transactions.insert(
            Transaction(
                type = TransactionType.INCOME,
                amountMinor = 1_000_00,
                accountId = eur,
                categoryId = SALARY,
                dateEpochDay = day(2026, 12, 1),
            ),
        )
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading }

        vm.delete()
        val outcome = awaitState { it.outcome != null }.outcome as SlipOutcome.Deleted

        assertEquals(id, outcome.transaction.id)
        assertEquals(1_000_00L, outcome.transaction.amountMinor)
        assertNull(transactions.getById(id))
    }

    @Test
    fun aNewEntryCanRepeat_andTheNextSlipStartsAtOnce() = runTest {
        subscribe()
        val open = openNew()
        assertNull(open.repeat)
        assertNull(open.nextDueEpochDay)
        vm.onAmountChange("9.99")
        vm.onCategoryChange(open.categories.first().id)
        vm.onDateChange(day(2026, 12, 31))
        vm.onRepeatChange(RepeatFrequency.MONTHLY)
        assertEquals(day(2027, 1, 31), awaitState { it.repeat != null && it.categoryId != null }.nextDueEpochDay)

        vm.save()
        awaitState { it.outcome is SlipOutcome.Saved }
        vm.consumeOutcome()

        assertEquals(1, storedFeed().size)
        val rule = recurring.observeAll().first().single().rule
        assertEquals(9_99L, rule.amountMinor)
        assertEquals(day(2027, 1, 31), rule.nextEpochDay)
        vm.openNew()
        assertNull(awaitState { it.isOpen && it.amountInput.isEmpty() }.repeat)
    }

    @Test
    fun aDueEntry_opensFilledIn_andSavingItChanged_leavesTheRuleAsItWas() = runTest {
        subscribe()
        recurring.insertRepeating(
            Transaction(
                type = TransactionType.TRANSFER,
                amountMinor = 100_00,
                accountId = eur,
                targetAccountId = usd,
                targetAmountMinor = 108_00,
                dateEpochDay = day(2026, 11, 12),
            ),
            RepeatFrequency.MONTHLY,
        )
        val rule = recurring.observeAll().first().single().rule
        val due = day(2026, 12, 12)

        vm.openDue(rule.id, due)
        val open = awaitState { it.isDue && !it.isLoading && it.targetAccounts.isNotEmpty() }
        assertTrue(open.needsTargetAmount)
        assertEquals(listOf("100.00", "108.00"), listOf(open.amountInput, open.targetAmountInput))
        assertEquals(due, open.dateEpochDay)
        assertNull(open.editingId)

        vm.onTargetAmountChange("105.50")
        vm.save()
        val saved = awaitState { it.outcome != null }.outcome as SlipOutcome.Saved
        assertTrue(saved.isDue)

        assertEquals(105_50L, transactions.getById(saved.transactionId)!!.targetAmountMinor)
        val after = recurring.observeAll().first().single().rule
        assertEquals(108_00L, after.targetAmountMinor)
        assertEquals(day(2027, 1, 12), after.nextEpochDay)
        val offer = notices.dueUndo.value!!
        assertEquals(listOf(due, saved.transactionId), listOf(offer.dueEpochDay, offer.written!!.id))

        // The ledger drew it a moment ago, and it has been written in since.
        vm.consumeOutcome()
        vm.openDue(rule.id, due)
        awaitState { it.outcome == SlipOutcome.EntryMissing && !it.isOpen }
        assertEquals(2, storedFeed().size)
    }

    @Test
    fun correctingAnEntryJustWrittenIn_endsTheOfferToTakeItBack() = runTest {
        subscribe()
        val id = transactions.insert(
            Transaction(type = TransactionType.EXPENSE, amountMinor = 5_00, accountId = eur, categoryId = GROCERIES, dateEpochDay = day(2026, 12, 8)),
        )
        notices.offerDueUndo(1, day(2026, 12, 8), transactions.getById(id), "Groceries", null)
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading && it.accounts.size == 4 }

        vm.onAmountChange("6.00")
        vm.save()
        awaitState { it.outcome is SlipOutcome.Saved }

        assertNull(notices.dueUndo.value)
    }

    @Test
    fun aSaveOrDeleteJustBeforeLeavingThePage_stillFinishes() = runTest {
        subscribe()
        val saving = openNew()
        vm.onAmountChange("12.50")
        vm.onCategoryChange(saving.categories.first().id)
        awaitState { it.amountInput == "12.50" && it.categoryId != null }
        vm.save()
        mainDispatcher.stopViewModels()
        val saved = storedFeed().single().transaction
        assertEquals(12_50L, saved.amountMinor)

        vm = mainDispatcher.track(TransactionSheetViewModel(accounts, categories, transactions, recurring, DbTestSupport.fixedClock(), notices))
        subscribe()
        vm.openEdit(saved.id)
        awaitState { it.editingId == saved.id && !it.isLoading }
        vm.delete()
        mainDispatcher.stopViewModels()
        assertNull(transactions.getById(saved.id))
        assertEquals(saved.id, notices.undos.value.single().transaction.id)
    }

    // endregion

    // region validation failures

    @Test
    fun missingCategory_mapsToTheCategoryField() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("5")

        vm.save()

        assertValidation(ValidationReason.MISSING_CATEGORY, SlipField.CATEGORY)
    }

    @Test
    fun zeroOrNegativeAmount_mapsToTheAmountField() = runTest {
        subscribe()
        openNew()
        vm.onCategoryChange(GROCERIES)
        listOf("0", "-5").forEach { input ->
            vm.onAmountChange(input)
            vm.save()
            assertValidation(ValidationReason.AMOUNT_NOT_POSITIVE, SlipField.AMOUNT)
        }
    }

    @Test
    fun transferWithoutTarget_mapsToTheTargetField() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onAmountChange("5")

        vm.save()

        assertValidation(ValidationReason.MISSING_TARGET_ACCOUNT, SlipField.TARGET_ACCOUNT)
    }

    @Test
    fun noAccounts_mapsToTheAccountField() = runTest {
        subscribe()
        accounts.observeAll().first().forEach { accounts.archive(it.id) }
        vm.openNew()
        awaitState { it.isOpen && it.accounts.isEmpty() }
        vm.onAmountChange("5")

        vm.save()

        assertValidation(ValidationReason.ACCOUNT_NOT_FOUND, SlipField.ACCOUNT)
    }

    @Test
    fun accountArchivedWhileTheSlipIsOpen_mapsToTheAccountField() = runTest {
        subscribe()
        openNew()
        vm.onCategoryChange(GROCERIES)
        vm.onAmountChange("5")
        accounts.archive(eur)
        awaitState { state -> state.accounts.none { it.id == eur } }

        vm.save()

        assertValidation(ValidationReason.ACCOUNT_ARCHIVED, SlipField.ACCOUNT)
    }

    @Test
    fun categoryArchivedWhileTheSlipIsOpen_isRefusedByTheRepository() = runTest {
        subscribe()
        openNew()
        vm.onCategoryChange(GROCERIES)
        vm.onAmountChange("5")
        categories.archive(GROCERIES)
        awaitState { state -> state.categories.none { it.id == GROCERIES } }

        vm.save()

        assertValidation(ValidationReason.CATEGORY_ARCHIVED, SlipField.CATEGORY)
    }

    @Test
    fun targetArchivedWhileTheSlipIsOpen_isRefusedByTheRepository() = runTest {
        subscribe()
        openNew()
        vm.onModeChange(EntryMode.TRANSFER)
        vm.onTargetAccountChange(eur2)
        vm.onAmountChange("5")
        accounts.archive(eur2)
        awaitState { state -> state.targetAccounts.none { it.id == eur2 } }

        vm.save()

        assertValidation(ValidationReason.TARGET_ACCOUNT_ARCHIVED, SlipField.TARGET_ACCOUNT)
    }

    @Test
    fun editingAnEntryThatWasDeleted_showsTheUnexpectedError() = runTest {
        subscribe()
        val id = transactions.insert(
            Transaction(
                type = TransactionType.EXPENSE,
                amountMinor = 1_00,
                accountId = eur,
                categoryId = GROCERIES,
                dateEpochDay = day(2026, 12, 1),
            ),
        )
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading && it.categories.isNotEmpty() }
        transactions.deleteById(id)

        vm.save()

        val state = awaitState { it.unexpectedError }
        assertTrue(state.isOpen)
        assertNull(state.outcome)
    }

    @Test
    fun openingAMissingEntry_closesTheSlip_andSaysSo() = runTest {
        subscribe()
        vm.openEdit(9_999)

        val state = awaitState { it.outcome != null }
        assertEquals(SlipOutcome.EntryMissing, state.outcome)
        assertFalse(state.isOpen)
        vm.consumeOutcome()
        assertNull(awaitState { it.outcome == null }.outcome)
    }

    // region sessions

    @Test
    fun dismissingWhileAnEntryLoads_keepsTheSlipClosed() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))

        vm.openEdit(id)
        vm.dismiss()
        settle()

        val state = vm.uiState.value
        assertFalse(state.isOpen)
        assertEquals("", state.amountInput)
    }

    @Test
    fun openingANewSlipWhileAnEntryLoads_keepsTheNewSlip() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))

        vm.openEdit(id)
        vm.openNew()
        awaitState { it.isOpen && !it.isLoading && it.accountId != null }
        settle()

        val state = vm.uiState.value
        assertTrue(state.isOpen)
        assertFalse(state.isEditing)
        assertEquals("", state.amountInput)
    }

    @Test
    fun aSaveFinishingAfterDismissAndANewSlip_doesNotMarkTheNewSlipSaved() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("12.50")
        vm.onCategoryChange(GROCERIES)

        vm.save()
        vm.dismiss()
        openNew()
        // The first slip's write still lands.
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (storedFeed().isEmpty()) delay(10) }
        }
        settle()

        val state = vm.uiState.value
        assertTrue(state.isOpen)
        assertNull(state.outcome)
        assertFalse(state.isSaving)
        assertEquals("", state.amountInput)
        assertEquals(1, storedFeed().size)
    }

    @Test
    fun aDeleteFinishingAfterDismiss_stillQueuesItsUndo() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading }
        val stored = transactions.getById(id)!!

        vm.delete()
        vm.dismiss()
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (notices.undos.value.isEmpty()) delay(10) }
        }

        assertEquals(listOf(stored), notices.undos.value.map { it.transaction })
        assertNull(transactions.getById(id))
        assertFalse(vm.uiState.value.isOpen)
    }

    @Test
    fun aDeleteOnAnOpenSlip_queuesItsUndo_andClosesTheSlip() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading }

        vm.delete()

        assertTrue(awaitState { it.outcome != null }.outcome is SlipOutcome.Deleted)
        assertEquals(id, notices.undos.value.single().transaction.id)
    }

    @Test
    fun aSaveFailingAfterDismiss_becomesALedgerMessage() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("12.50")
        vm.onCategoryChange(GROCERIES)
        // The slip checks the account itself but leaves the category to the repository.
        categories.archive(GROCERIES)
        awaitState { state -> state.categories.none { it.id == GROCERIES } }

        vm.save()
        vm.dismiss()
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (notices.messages.value.isEmpty()) delay(10) }
        }

        assertEquals(
            listOf(LedgerMessage.SaveFailed(ValidationReason.CATEGORY_ARCHIVED)),
            notices.messages.value.map { it.message },
        )
        assertTrue(storedFeed().isEmpty())
        val state = vm.uiState.value
        assertFalse(state.isOpen)
        assertNull(state.validationError)
    }

    @Test
    fun aSaveFailingOnAnOpenSlip_staysOnTheSlip() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("12.50")
        vm.onCategoryChange(GROCERIES)
        categories.archive(GROCERIES)
        awaitState { state -> state.categories.none { it.id == GROCERIES } }

        vm.save()

        assertEquals(ValidationReason.CATEGORY_ARCHIVED, awaitState { it.validationError != null }.validationError)
        assertTrue(notices.messages.value.isEmpty())
    }

    @Test
    fun aDeleteThatFindsNothing_closesTheSlipAsMissing_withoutAFailure() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading }
        transactions.deleteById(id)

        vm.delete()

        val state = awaitState { it.outcome == SlipOutcome.EntryMissing }
        assertFalse(state.isSaving)
        assertFalse(state.unexpectedError)
        assertTrue(notices.messages.value.isEmpty())
        assertTrue(notices.undos.value.isEmpty())
    }

    @Test
    fun aDeleteThrowing_isCaught_andShownOnTheSlip() = runTest {
        subscribe()
        val id = transactions.insert(expense(4_20))
        vm.openEdit(id)
        awaitState { it.editingId == id && !it.isLoading }
        // Room cancels its own scope on close, so every query now throws a CancellationException
        // that is not the slip's: a database failure, not the slip being cancelled.
        db.close()

        vm.delete()

        val state = awaitState { it.unexpectedError }
        assertTrue(state.isOpen)
        assertFalse(state.isSaving)
        assertTrue(notices.undos.value.isEmpty())
    }

    /** Gives a dropped load or save time to land, in real time, before the state is checked. */
    private suspend fun settle() = withContext(Dispatchers.Default) { delay(300) }

    private fun expense(amount: Long) = Transaction(
        type = TransactionType.EXPENSE,
        amountMinor = amount,
        accountId = eur,
        categoryId = GROCERIES,
        dateEpochDay = day(2026, 12, 1),
    )

    // endregion

    @Test
    fun anEdit_clearsTheLastValidationError() = runTest {
        subscribe()
        openNew()
        vm.onAmountChange("5")
        vm.save()
        awaitState { it.validationError != null }

        vm.onCategoryChange(GROCERIES)

        assertNull(awaitState { it.categoryId == GROCERIES }.validationError)
    }

    @Test
    fun everyValidationReason_hasAFieldAndItsOwnMessage() {
        val messages = ValidationReason.entries.map { reason ->
            assertNotNull(reason.field)
            reason.messageRes
        }
        assertEquals(ValidationReason.entries.size, messages.toSet().size)
    }

    private suspend fun assertValidation(reason: ValidationReason, field: SlipField) {
        val state = awaitState { it.validationError != null && !it.isSaving }
        assertEquals(reason, state.validationError)
        assertEquals(field, state.validationError!!.field)
        assertTrue(state.isOpen)
        assertNull(state.outcome)
        // Reset so the next save in the same test is observed afresh.
        vm.onNoteChange(state.note)
        awaitState { it.validationError == null }
    }

    private companion object {
        const val GROCERIES = 1L
        const val SALARY = 15L
    }
}
