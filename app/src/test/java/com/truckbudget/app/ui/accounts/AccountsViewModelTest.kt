package com.truckbudget.app.ui.accounts

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.ui.MainDispatcherRule
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
class AccountsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferences: UserPreferencesRepository
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var vm: AccountsViewModel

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
        vm = viewModel(SavedStateHandle())
    }

    private fun viewModel(handle: SavedStateHandle) =
        mainDispatcher.track(AccountsViewModel(handle, accounts, preferences))

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        mainDispatcher.stopViewModels()
        db.close()
    }

    private fun TestScope.subscribe() {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    private suspend fun awaitState(predicate: (AccountsUiState) -> Boolean) =
        vm.uiState.awaitValue(predicate = predicate)

    @Test
    fun theFormOpenedOnArrival_doesNotOpenAgain_afterAnUnlockOrARestart() = runTest {
        val handle = SavedStateHandle()
        vm = viewModel(handle)
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        vm.startCreateOnArrival()
        vm.uiState.awaitValue { it.editor != null }
        vm.onNameChange("Draft")

        // Unlocking composes the page again, and it asks again.
        vm.startCreateOnArrival()
        assertEquals("Draft", vm.uiState.awaitValue { it.editor?.name == "Draft" }.editor!!.name)
        vm.dismissEditor()
        vm.startCreateOnArrival()
        val restarted = viewModel(handle)
        backgroundScope.launch(mainDispatcher.dispatcher) { restarted.uiState.collect {} }
        restarted.startCreateOnArrival()
        withContext(Dispatchers.Default) { delay(200) }
        assertNull(vm.uiState.awaitValue { it.editor == null }.editor)
        assertNull(restarted.uiState.awaitValue { !it.isLoading }.editor)
    }

    @Test
    fun startCreate_preselectsTheDefaultCurrency() = runTest {
        subscribe()
        preferences.setDefaultCurrencyCode("JPY")

        vm.startCreate()

        val editor = awaitState { it.editor != null }.editor!!
        assertTrue(editor.isNew)
        assertEquals("JPY", editor.currencyCode)
    }

    @Test
    fun save_createsTheAccount_withItsParsedStartingBalance() = runTest {
        subscribe()
        vm.startCreate()
        awaitState { it.editor != null }
        vm.onNameChange("  Main card ")
        vm.onTypeChange(AccountType.SAVINGS)
        vm.onCurrencyChange("EUR")
        vm.onInitialBalanceChange("-12.34")

        vm.save()

        val state = awaitState { it.editor == null && it.active.isNotEmpty() }
        val row = state.active.single()
        assertEquals("Main card", row.name)
        assertEquals(AccountType.SAVINGS, row.type)
        assertEquals("EUR", row.currencyCode)
        assertEquals(-12_34L, row.balanceMinor)
    }

    @Test
    fun blankStartingBalance_meansZero() = runTest {
        subscribe()
        vm.startCreate()
        awaitState { it.editor != null }
        vm.onNameChange("Cash")

        vm.save()

        assertEquals(0L, awaitState { it.active.isNotEmpty() }.active.single().balanceMinor)
    }

    @Test
    fun invalidForm_showsFieldErrors_andSavesNothing() = runTest {
        subscribe()
        vm.startCreate()
        awaitState { it.editor != null }
        vm.onCurrencyChange("EUR")
        vm.onInitialBalanceChange("1.234")

        vm.save()

        val editor = awaitState { it.editor?.nameError == true }.editor!!
        assertEquals(MoneyParseError.TOO_MANY_DECIMALS, editor.balanceError)
        assertEquals(0L, db.countRows("accounts"))

        vm.onNameChange("Named")
        vm.onInitialBalanceChange("1.23")
        val fixed = awaitState { it.editor?.initialBalanceInput == "1.23" }.editor!!
        assertFalse(fixed.nameError)
        assertNull(fixed.balanceError)
    }

    @Test
    fun refusedCurrencyChange_becomesAFieldError() = runTest {
        subscribe()
        val id = accounts.insert(account("Card", "EUR"))
        transactions.insert(expense(id, 5_00))
        vm.startEdit(id)
        awaitState { it.editor?.id == id }

        vm.onCurrencyChange("USD")
        vm.save()

        val editor = awaitState { it.editor?.currencyError != null }.editor!!
        assertEquals(CurrencyError.LOCKED, editor.currencyError)
        assertFalse(editor.isSaving)
        assertEquals("EUR", accounts.getById(id)!!.currencyCode)
    }

    @Test
    fun edit_updatesNameAndKeepsCreationTime() = runTest {
        subscribe()
        val id = accounts.insert(account("Card", "EUR", initial = 10_00, createdAt = 777))
        vm.startEdit(id)
        val loaded = awaitState { it.editor?.id == id }.editor!!
        assertEquals("10.00", loaded.initialBalanceInput)

        vm.onNameChange("Renamed")
        vm.save()

        awaitState { it.editor == null && it.active.any { row -> row.name == "Renamed" } }
        val stored = accounts.getById(id)!!
        assertEquals("Renamed", stored.name)
        assertEquals(777L, stored.createdAtUtc)
        assertEquals(10_00L, stored.initialBalanceMinor)
    }

    @Test
    fun archive_needsConfirmation_thenMovesTheAccountToArchived() = runTest {
        subscribe()
        val id = accounts.insert(account("Old card", "EUR"))
        vm.startEdit(id)
        awaitState { it.editor?.id == id }

        vm.requestArchive()
        assertEquals(id, awaitState { it.archiveCandidate != null }.archiveCandidate!!.id)
        vm.cancelArchive()
        assertNull(awaitState { it.archiveCandidate == null }.archiveCandidate)
        assertFalse(accounts.getById(id)!!.isArchived)

        vm.requestArchive()
        awaitState { it.archiveCandidate != null }
        vm.confirmArchive()

        val state = awaitState { it.archived.isNotEmpty() && it.active.isEmpty() && it.pendingUndo != null }
        assertTrue(state.active.isEmpty())
        assertEquals(id, state.archived.single().id)
        assertNull(state.editor)
        assertOffer(id, "Old card", state.pendingUndo)
        assertNull(state.message)
    }

    private fun assertOffer(accountId: Long, name: String, offer: ArchiveUndo?) {
        assertNotNull(offer)
        assertEquals(accountId, offer!!.accountId)
        assertEquals(name, offer.name)
    }

    @Test
    fun archivingTheSameAccountAgain_getsAFreshOfferKey() = runTest {
        subscribe()
        val id = accounts.insert(account("Old card", "EUR"))
        archiveFromTheForm(id)
        val first = awaitState { it.pendingUndo != null }.pendingUndo!!
        vm.undoArchive(first.key)
        awaitState { it.pendingUndo == null && it.active.isNotEmpty() }

        archiveFromTheForm(id)

        val second = awaitState { it.pendingUndo != null }.pendingUndo!!
        assertEquals(id, second.accountId)
        assertNotEquals(first.key, second.key)
    }

    /** Opens the form on [id], asks to archive it and confirms, as the screen does. */
    private suspend fun archiveFromTheForm(id: Long) {
        vm.startEdit(id)
        awaitState { it.editor?.id == id }
        vm.requestArchive()
        awaitState { it.archiveCandidate?.id == id }
        vm.confirmArchive()
        awaitState { it.editor == null && it.archiveCandidate == null }
    }

    @Test
    fun theArchiveUndo_survivesLeavingTheScreen_andBringsTheAccountBack() = runTest {
        val screen = backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
        val id = accounts.insert(account("Old card", "EUR"))
        archiveFromTheForm(id)
        awaitState { it.pendingUndo != null }

        // Another tab: the accounts screen stops collecting, longer than the sharing timeout.
        screen.cancel()
        advanceTimeBy(10_000)
        subscribe()
        val offer = awaitState { !it.isLoading }.pendingUndo
        assertOffer(id, "Old card", offer)

        vm.undoArchive(offer!!.key)

        val state = awaitState { it.active.isNotEmpty() && it.archived.isEmpty() && it.message != null }
        assertNull(state.pendingUndo)
        assertEquals(AccountsMessage.Restored("Old card"), state.message)
        assertFalse(accounts.getById(id)!!.isArchived)
    }

    @Test
    fun twoArchives_queueTwoOffers_andBothCanBeUndone() = runTest {
        subscribe()
        val a = accounts.insert(account("Card A", "EUR", createdAt = 1))
        val b = accounts.insert(account("Card B", "EUR", createdAt = 2))
        archiveFromTheForm(a)
        archiveFromTheForm(b)

        val first = awaitState { it.pendingUndo != null && it.queuedUndos == 1 }
        assertOffer(a, "Card A", first.pendingUndo)
        vm.undoArchive(first.pendingUndo!!.key)
        val second = awaitState { it.pendingUndo?.accountId == b }.pendingUndo
        assertOffer(b, "Card B", second)
        vm.undoArchive(second!!.key)

        val state = awaitState { it.active.size == 2 && it.archived.isEmpty() && it.pendingUndo == null }
        assertEquals(0, state.queuedUndos)
        assertFalse(accounts.getById(a)!!.isArchived)
        assertFalse(accounts.getById(b)!!.isArchived)
    }

    @Test
    fun restoringFromTheArchivedList_dropsThatAccountsQueuedUndo() = runTest {
        subscribe()
        val a = accounts.insert(account("Card A", "EUR", createdAt = 1))
        val b = accounts.insert(account("Card B", "EUR", createdAt = 2))
        archiveFromTheForm(a)
        archiveFromTheForm(b)
        val staleKey = awaitState { it.queuedUndos == 1 }.pendingUndo!!.key

        vm.restore(a)

        val state = awaitState { it.pendingUndo?.accountId == b }
        assertEquals(0, state.queuedUndos)
        // The stale offer for A is gone, so taking it does nothing.
        vm.undoArchive(staleKey)
        assertOffer(b, "Card B", awaitState { it.active.any { r -> r.id == a } }.pendingUndo)
    }

    @Test
    fun lettingTheArchiveUndoGo_keepsTheAccountArchived() = runTest {
        subscribe()
        val id = accounts.insert(account("Old card", "EUR"))
        archiveFromTheForm(id)
        val key = awaitState { it.pendingUndo != null }.pendingUndo!!.key

        vm.dismissArchiveUndo(key)
        vm.undoArchive(key)

        assertNull(awaitState { it.pendingUndo == null }.pendingUndo)
        assertTrue(accounts.getById(id)!!.isArchived)
    }

    @Test
    fun restore_bringsAnArchivedAccountBack() = runTest {
        subscribe()
        val id = accounts.insert(account("Old card", "EUR"))
        accounts.archive(id)
        vm.toggleArchived()
        assertTrue(awaitState { it.archived.isNotEmpty() }.showArchived)

        vm.restore(id)

        // The active and archived lists come from two flows; wait for both to settle.
        val state = awaitState { it.active.isNotEmpty() && it.archived.isEmpty() && it.message != null }
        assertTrue(state.archived.isEmpty())
        assertEquals(AccountsMessage.Restored("Old card"), state.message)
        vm.consumeMessage()
        assertNull(awaitState { it.message == null }.message)
    }
}
