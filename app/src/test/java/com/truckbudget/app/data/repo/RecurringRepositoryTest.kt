package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.service.ValidationReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecurringRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository
    private lateinit var recurring: RecurringRepository
    private var eur = 0L
    private var usd = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
        recurring = RecurringRepository(db, transactions)
        eur = accounts.insert(account("Card", "EUR"))
        usd = accounts.insert(account("Dollars", "USD"))
    }

    @After
    fun tearDown() = db.close()

    private suspend fun rule() = recurring.observeAll().first().single().rule

    private suspend fun feed() = transactions.observeFeed().first().map { it.transaction }

    @Test
    fun aRepeatingEntry_isWrittenOnce_andComesDueOnItsNextDate() = runTest {
        val draft = expense(eur, 9_99, date = day(2026, 12, 31)).copy(note = "Music")
        val id = recurring.insertRepeating(draft, RepeatFrequency.MONTHLY)

        assertEquals(id, feed().single().id)
        val details = recurring.observeAll().first().single()
        assertEquals("Card", details.accountName)
        assertEquals("Groceries", details.categoryName)
        assertEquals(day(2026, 12, 31), details.rule.anchorEpochDay)
        assertEquals(day(2027, 1, 31), details.rule.nextEpochDay)
    }

    @Test
    fun writingADueEntry_datesItThatDay_movesOn_andASecondTapDoesNothing() = runTest {
        recurring.insertRepeating(expense(eur, 9_99, date = day(2026, 12, 31)).copy(note = "Music"), RepeatFrequency.MONTHLY)
        val due = rule().nextEpochDay

        val written = recurring.writeDue(rule().id, due)!!

        val entry = transactions.getById(written.id)!!
        assertEquals(day(2027, 1, 31), entry.dateEpochDay)
        assertEquals(9_99L, entry.amountMinor)
        assertEquals("Music", entry.note)
        assertEquals(day(2027, 2, 28), rule().nextEpochDay)
        assertNull(recurring.writeDue(rule().id, due))
        assertFalse(recurring.skipDue(rule().id, due))
        assertEquals(2, feed().size)
    }

    @Test
    fun skipping_movesOnWithoutAnEntry_andStoppingKeepsTheEntries() = runTest {
        recurring.insertRepeating(expense(eur, 5_00, date = day(2026, 12, 1)), RepeatFrequency.WEEKLY)

        assertTrue(recurring.skipDue(rule().id, day(2026, 12, 8)))
        assertEquals(day(2026, 12, 15), rule().nextEpochDay)
        assertEquals(1, feed().size)

        val id = rule().id
        assertTrue(recurring.stop(id))
        assertFalse(recurring.stop(id))
        assertNull(recurring.writeDue(id, day(2026, 12, 15)))
        assertEquals(1, feed().size)
    }

    @Test
    fun aDueEntryCanBeChanged_withoutChangingTheRule() = runTest {
        recurring.insertRepeating(expense(eur, 9_99, date = day(2026, 12, 31)).copy(note = "Music"), RepeatFrequency.MONTHLY)
        val due = rule().nextEpochDay
        val entry = recurring.dueEntry(rule().id, due)!!
        assertEquals(1, feed().size)

        val written = recurring.writeDue(rule().id, due, entry.copy(amountMinor = 11_99, dateEpochDay = due + 1))!!

        assertEquals(11_99L, written.amountMinor)
        assertEquals(due + 1, written.dateEpochDay)
        assertEquals(9_99L, rule().amountMinor)
        assertEquals(day(2027, 2, 28), rule().nextEpochDay)
        assertNull(recurring.dueEntry(rule().id, due))
    }

    @Test
    fun undoingWriteInAndSkip_makesTheDateDueAgain_once() = runTest {
        recurring.insertRepeating(expense(eur, 9_99, date = day(2026, 12, 31)), RepeatFrequency.MONTHLY)
        val id = rule().id
        val due = rule().nextEpochDay

        val written = recurring.writeDue(id, due)!!
        assertTrue(recurring.undoDue(id, due, written))
        assertEquals(due, rule().nextEpochDay)
        assertEquals(1, feed().size)
        assertFalse(recurring.undoDue(id, due, written))

        assertTrue(recurring.skipDue(id, due))
        assertTrue(recurring.undoDue(id, due, null))
        assertEquals(due, rule().nextEpochDay)
        assertEquals(1, feed().size)
    }

    @Test
    fun undo_isRefused_onceTheRuleMovedOnOrStopped_orTheIdIsAnotherEntry() = runTest {
        recurring.insertRepeating(expense(eur, 5_00, date = day(2026, 12, 1)), RepeatFrequency.WEEKLY)
        val id = rule().id
        val first = recurring.writeDue(id, day(2026, 12, 8))!!

        assertFalse(recurring.undoDue(id, day(2026, 12, 8), first.copy(createdAtUtc = first.createdAtUtc + 1)))
        assertEquals(2, feed().size)

        recurring.skipDue(id, day(2026, 12, 15))
        assertFalse(recurring.undoDue(id, day(2026, 12, 8), first))
        assertEquals(day(2026, 12, 22), rule().nextEpochDay)

        recurring.stop(id)
        assertFalse(recurring.undoDue(id, day(2026, 12, 15), null))
        assertEquals(2, feed().size)
    }

    @Test
    fun undo_neverDeletesAnEntryThatWasCorrectedSince() = runTest {
        recurring.insertRepeating(expense(eur, 5_00, date = day(2026, 12, 1)), RepeatFrequency.WEEKLY)
        val written = recurring.writeDue(rule().id, day(2026, 12, 8))!!
        transactions.update(written.copy(amountMinor = 6_00))

        assertFalse(recurring.undoDue(rule().id, day(2026, 12, 8), written))

        assertEquals(6_00L, transactions.getById(written.id)!!.amountMinor)
        assertEquals(day(2026, 12, 15), rule().nextEpochDay)
    }

    @Test
    fun aTransferBetweenCurrencies_repeatsBothAmounts() = runTest {
        recurring.insertRepeating(transfer(eur, usd, 100_00, 108_00, day(2026, 12, 1)), RepeatFrequency.MONTHLY)

        val entry = recurring.writeDue(rule().id, day(2027, 1, 1))!!

        assertEquals(usd, entry.targetAccountId)
        assertEquals(108_00L, entry.targetAmountMinor)
    }

    @Test
    fun aRefusedDraft_leavesNeitherEntryNorRule() = runTest {
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE) {
            recurring.insertRepeating(expense(eur, 0), RepeatFrequency.WEEKLY)
        }
        assertEquals(0L, db.countRows("transactions"))
        assertEquals(0L, db.countRows("recurring_rules"))
    }

    @Test
    fun aDueEntryOnAnArchivedAccount_isRefused_andStaysDue() = runTest {
        recurring.insertRepeating(expense(eur, 5_00, date = day(2026, 12, 1)), RepeatFrequency.WEEKLY)
        accounts.archive(eur)

        assertInvalid(ValidationReason.ACCOUNT_ARCHIVED) { recurring.writeDue(rule().id, day(2026, 12, 8)) }

        assertEquals(day(2026, 12, 8), rule().nextEpochDay)
        assertEquals(1, feed().size)
        assertTrue(recurring.skipDue(rule().id, day(2026, 12, 8)))
    }

    @Test
    fun anAccountARuleUses_keepsItsCurrency_evenWithoutEntries() = runTest {
        val id = recurring.insertRepeating(transfer(eur, usd, 1_00, 1_08, day(2026, 12, 1)), RepeatFrequency.WEEKLY)
        transactions.deleteById(id)

        listOf(eur, usd).forEach { account ->
            try {
                accounts.update(accounts.getById(account)!!.copy(currencyCode = "GBP"))
                fail("The currency of $account changed")
            } catch (_: IllegalArgumentException) {
            }
        }
        recurring.stop(rule().id)
        accounts.update(accounts.getById(eur)!!.copy(currencyCode = "GBP"))
    }

    private suspend fun assertInvalid(reason: ValidationReason, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected $reason")
        } catch (error: InvalidTransactionException) {
            assertEquals(reason, error.reason)
        }
    }
}
