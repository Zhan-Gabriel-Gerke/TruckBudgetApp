package com.truckbudget.app.data.db

import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.db.entity.AccountWithBalance
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The live balance query of specification section 5.1 (`AccountDao.observeActiveWithBalance`). */
@RunWith(RobolectricTestRunner::class)
class AccountBalanceQueryTest {

    private lateinit var db: AppDatabase
    private lateinit var accounts: AccountRepository
    private lateinit var transactions: TransactionRepository

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        accounts = AccountRepository(db, clock)
        transactions = TransactionRepository(db, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun balance_isInitialPlusIncomeMinusExpenseMinusOutgoingPlusIncomingTransfers() = runTest {
        val a = accounts.insert(account("A", "EUR", initial = 1_000))
        val b = accounts.insert(account("B", "EUR", initial = -300))

        transactions.insert(income(a, 500))
        transactions.insert(expense(a, 200))
        transactions.insert(transfer(from = a, to = b, amount = 100))
        transactions.insert(transfer(from = b, to = a, amount = 50))

        val balances = balancesById()
        assertEquals(1_000 + 500 - 200 - 100 + 50L, balances.getValue(a))
        assertEquals(-300 + 100 - 50L, balances.getValue(b))
    }

    @Test
    fun accountWithoutTransactions_hasItsInitialBalance() = runTest {
        val a = accounts.insert(account("A", "EUR", initial = -12_34))

        assertEquals(-12_34L, balancesById().getValue(a))
    }

    @Test
    fun balance_updatesReactivelyAfterInsertUpdateAndDelete() = runTest {
        val a = accounts.insert(account("A", "EUR", initial = 1_000))
        val emissions = Channel<List<AccountWithBalance>>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            db.accountDao().observeActiveWithBalance().collect { emissions.send(it) }
        }
        suspend fun awaitBalance(expected: Long) = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (emissions.receive().single { it.account.id == a }.currentBalanceMinor != expected) {
                    // Room may emit intermediate or repeated values; wait for the expected one.
                }
            }
        }

        try {
            awaitBalance(1_000)

            val id = transactions.insert(income(a, 500))
            awaitBalance(1_500)

            transactions.update(transactions.getById(id)!!.copy(amountMinor = 700))
            awaitBalance(1_700)

            transactions.update(
                transactions.getById(id)!!.copy(type = TransactionType.EXPENSE, categoryId = GROCERIES),
            )
            awaitBalance(300)

            transactions.deleteById(id)
            awaitBalance(1_000)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun archivedAccounts_areExcluded() = runTest {
        val a = accounts.insert(account("A", "EUR", initial = 1_000))
        val b = accounts.insert(account("B", "EUR", initial = 0))
        transactions.insert(transfer(from = b, to = a, amount = 250))

        accounts.archive(b)

        val active = db.accountDao().observeActiveWithBalance()
            .awaitValue { list -> list.none { it.account.id == b } }
        assertEquals(listOf(a), active.map { it.account.id })
        // Archiving does not rewrite history: the transfer from the archived account still counts.
        assertEquals(1_250L, active.single().currentBalanceMinor)
        assertFalse(active.single().account.isArchived)
    }

    @Test
    fun accounts_areOrderedByCreationTime() = runTest {
        val late = accounts.insert(account("Late", "EUR", createdAt = 2_000))
        val early = accounts.insert(account("Early", "EUR", createdAt = 1_000))

        val ids = db.accountDao().observeActiveWithBalance().first().map { it.account.id }

        assertEquals(listOf(early, late), ids)
    }

    @Test
    fun multiCurrencyTransfer_debitsSourceAmountAndCreditsTargetAmount() = runTest {
        val eur = accounts.insert(account("Euro card", "EUR", initial = 100_00))
        val usd = accounts.insert(account("Dollar card", "USD", initial = 0))

        transactions.insert(transfer(from = eur, to = usd, amount = 50_00, targetAmount = 54_00))

        val balances = balancesById()
        assertEquals(50_00L, balances.getValue(eur))
        assertEquals(54_00L, balances.getValue(usd))
    }

    @Test
    fun sameCurrencyTransferWithoutTargetAmount_creditsTheSourceAmount() = runTest {
        val first = accounts.insert(account("Card", "EUR", initial = 100_00))
        val second = accounts.insert(account("Cash", "EUR", initial = 10_00))

        transactions.insert(transfer(from = first, to = second, amount = 30_00))

        val balances = balancesById()
        assertEquals(70_00L, balances.getValue(first))
        assertEquals(40_00L, balances.getValue(second))
    }

    private suspend fun balancesById(): Map<Long, Long> =
        db.accountDao().observeActiveWithBalance().first()
            .associate { it.account.id to it.currentBalanceMinor }

    companion object {
        const val GROCERIES = 1L
        const val SALARY = 15L
        val DATE = day(2026, 12, 10)

        fun account(name: String, currency: String, initial: Long = 0, createdAt: Long = 0) = Account(
            name = name,
            type = AccountType.CARD,
            currencyCode = currency,
            initialBalanceMinor = initial,
            createdAtUtc = createdAt,
        )

        fun income(account: Long, amount: Long, date: Long = DATE) = Transaction(
            type = TransactionType.INCOME,
            amountMinor = amount,
            accountId = account,
            categoryId = SALARY,
            dateEpochDay = date,
        )

        fun expense(account: Long, amount: Long, category: Long = GROCERIES, date: Long = DATE) =
            Transaction(
                type = TransactionType.EXPENSE,
                amountMinor = amount,
                accountId = account,
                categoryId = category,
                dateEpochDay = date,
            )

        fun transfer(from: Long, to: Long, amount: Long, targetAmount: Long? = null, date: Long = DATE) =
            Transaction(
                type = TransactionType.TRANSFER,
                amountMinor = amount,
                accountId = from,
                targetAccountId = to,
                targetAmountMinor = targetAmount,
                dateEpochDay = date,
            )
    }
}
