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

        val entry = transactions.getById(written)!!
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
    fun aTransferBetweenCurrencies_repeatsBothAmounts() = runTest {
        recurring.insertRepeating(transfer(eur, usd, 100_00, 108_00, day(2026, 12, 1)), RepeatFrequency.MONTHLY)

        val entry = transactions.getById(recurring.writeDue(rule().id, day(2027, 1, 1))!!)!!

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
