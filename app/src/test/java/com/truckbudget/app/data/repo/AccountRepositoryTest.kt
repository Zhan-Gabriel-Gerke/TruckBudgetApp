package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: AccountRepository

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        repo = AccountRepository(db, DbTestSupport.fixedClock())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insert_rejectsBlankNames() = runTest {
        listOf("", " ", "\t\n").forEach { name ->
            assertRejected<IllegalArgumentException> { repo.insert(account(name, "EUR")) }
        }
        assertEquals(0L, db.countRows("accounts"))
    }

    @Test
    fun insert_rejectsCodesThatAreNotIso4217() = runTest {
        listOf("eur", "EURO", "EU", "ABC", "", " EUR", "€").forEach { code ->
            assertRejected<IllegalArgumentException> { repo.insert(account("Card", code)) }
        }
        assertEquals(0L, db.countRows("accounts"))
    }

    @Test
    fun insert_acceptsIso4217CodesAndStoresEveryField() = runTest {
        val id = repo.insert(
            Account(name = "Savings", type = AccountType.SAVINGS, currencyCode = "RUB", initialBalanceMinor = -5_00),
        )

        val stored = repo.getById(id)!!
        assertEquals("Savings", stored.name)
        assertEquals(AccountType.SAVINGS, stored.type)
        assertEquals("RUB", stored.currencyCode)
        assertEquals(-5_00L, stored.initialBalanceMinor)
        assertEquals(DbTestSupport.NOW.toEpochMilli(), stored.createdAtUtc)
        listOf("USD", "JPY", "GBP").forEach { repo.insert(account("Card $it", it)) }
        assertEquals(4L, db.countRows("accounts"))
    }

    @Test
    fun update_validatesAndRequiresAnExistingRow() = runTest {
        val id = repo.insert(account("Card", "EUR"))
        val stored = repo.getById(id)!!

        assertRejected<IllegalArgumentException> { repo.update(stored.copy(name = " ")) }
        assertRejected<IllegalArgumentException> { repo.update(stored.copy(currencyCode = "XYZ1")) }
        assertRejected<IllegalStateException> { repo.update(stored.copy(id = 999)) }
        assertEquals(stored, repo.getById(id))

        repo.update(stored.copy(name = "Renamed", currencyCode = "USD"))
        assertEquals("Renamed", repo.getById(id)!!.name)
        assertEquals("USD", repo.getById(id)!!.currencyCode)
    }

    @Test
    fun update_rejectsACurrencyChangeOnceTransactionsReferToTheAccount() = runTest {
        val source = repo.insert(account("Source", "EUR"))
        val target = repo.insert(account("Target", "EUR"))
        val unused = repo.insert(account("Unused", "EUR"))
        val transactions = TransactionRepository(db, DbTestSupport.fixedClock())
        transactions.insert(expense(source, 100))
        transactions.insert(transfer(from = source, to = target, amount = 50))
        // Only the target side of a transfer refers to this account.
        val targetOnly = repo.insert(account("Target only", "EUR"))
        val other = repo.insert(account("Other", "EUR"))
        transactions.insert(transfer(from = other, to = targetOnly, amount = 10))

        listOf(source, target, targetOnly).forEach { id ->
            val stored = repo.getById(id)!!
            assertRejected<IllegalArgumentException> { repo.update(stored.copy(currencyCode = "USD")) }
            assertEquals(stored, repo.getById(id))
            // Other fields still change when the currency stays the same.
            repo.update(stored.copy(name = "Renamed $id"))
            assertEquals("Renamed $id", repo.getById(id)!!.name)
        }

        repo.update(repo.getById(unused)!!.copy(currencyCode = "USD"))
        assertEquals("USD", repo.getById(unused)!!.currencyCode)
    }

    @Test
    fun update_rejectsACurrencyChangeToAnotherScaleEvenWithoutTransactions() = runTest {
        val id = repo.insert(account("Card", "EUR"))
        val stored = repo.getById(id)!!

        listOf("JPY", "KWD", "IQD").forEach { code ->
            assertRejected<IllegalArgumentException> { repo.update(stored.copy(currencyCode = code)) }
        }
        assertEquals(stored, repo.getById(id))

        // Same scale and no transactions: allowed, and back again.
        repo.update(stored.copy(currencyCode = "GBP"))
        assertEquals("GBP", repo.getById(id)!!.currencyCode)
        val yen = repo.insert(account("Yen", "JPY"))
        repo.update(repo.getById(yen)!!.copy(currencyCode = "KRW"))
        assertEquals("KRW", repo.getById(yen)!!.currencyCode)
    }

    @Test
    fun insert_rejectsANonZeroId() = runTest {
        val existing = repo.insert(account("Card", "EUR"))

        assertRejected<IllegalArgumentException> { repo.insert(account("Copy", "EUR").copy(id = existing)) }
        assertRejected<IllegalArgumentException> { repo.insert(account("New", "EUR").copy(id = 777)) }
        assertEquals(1L, db.countRows("accounts"))
        assertEquals("Card", repo.getById(existing)!!.name)
    }

    @Test
    fun update_keepsTheStoredCreationTime() = runTest {
        val id = repo.insert(account("Card", "EUR"))
        val created = repo.getById(id)!!.createdAtUtc

        repo.update(repo.getById(id)!!.copy(name = "Renamed", createdAtUtc = 0))

        val stored = repo.getById(id)!!
        assertEquals("Renamed", stored.name)
        assertEquals(created, stored.createdAtUtc)
    }

    @Test
    fun archive_hidesTheAccountFromBalancesButKeepsIt() = runTest {
        val kept = repo.insert(account("Kept", "EUR"))
        val archived = repo.insert(account("Archived", "EUR"))

        repo.archive(archived)

        assertEquals(listOf(kept), repo.observeActiveWithBalance().first().map { it.account.id })
        val all = repo.observeAll().first()
        assertEquals(listOf(kept, archived), all.map { it.id })
        assertTrue(all.single { it.id == archived }.isArchived)
        assertEquals(2L, db.countRows("accounts"))
    }

    @Test
    fun archive_ofAMissingAccount_throwsIllegalStateException() = runTest {
        assertRejected<IllegalStateException> { repo.archive(999) }
    }

    private suspend inline fun <reified E : Throwable> assertRejected(block: () -> Unit) {
        try {
            block()
            fail("Expected ${E::class.simpleName}")
        } catch (error: Throwable) {
            if (error !is E) throw error
        }
    }
}
