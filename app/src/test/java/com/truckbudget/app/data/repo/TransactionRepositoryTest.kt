package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.db.MutableClock
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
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
class TransactionRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var clock: MutableClock
    private lateinit var accounts: AccountRepository
    private lateinit var categories: CategoryRepository
    private lateinit var repo: TransactionRepository

    private var eur = 0L
    private var eur2 = 0L
    private var usd = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        clock = MutableClock()
        accounts = AccountRepository(db, clock)
        categories = CategoryRepository(db)
        repo = TransactionRepository(db, clock)
        eur = accounts.insert(account("Euro card", "EUR"))
        eur2 = accounts.insert(account("Euro cash", "EUR"))
        usd = accounts.insert(account("Dollar card", "USD"))
    }

    @After
    fun tearDown() {
        db.close()
    }

    // region validation on insert

    @Test
    fun insert_rejectsZeroAmount() = assertInsertRejected(
        expense(eur, 0),
        ValidationReason.AMOUNT_NOT_POSITIVE,
    )

    @Test
    fun insert_rejectsNegativeAmount() = assertInsertRejected(
        income(eur, -5),
        ValidationReason.AMOUNT_NOT_POSITIVE,
    )

    @Test
    fun insert_rejectsNegativeTransferAmount() = assertInsertRejected(
        transfer(from = eur, to = eur2, amount = -1),
        ValidationReason.AMOUNT_NOT_POSITIVE,
    )

    @Test
    fun insert_rejectsUnknownAccount() = assertInsertRejected(
        expense(999, 100),
        ValidationReason.ACCOUNT_NOT_FOUND,
    )

    @Test
    fun insert_rejectsIncomeOrExpenseWithoutCategory() {
        assertInsertRejected(expense(eur, 100).copy(categoryId = null), ValidationReason.MISSING_CATEGORY)
        assertInsertRejected(income(eur, 100).copy(categoryId = null), ValidationReason.MISSING_CATEGORY)
    }

    @Test
    fun insert_rejectsUnknownCategory() = assertInsertRejected(
        expense(eur, 100, category = 999),
        ValidationReason.MISSING_CATEGORY,
    )

    @Test
    fun insert_rejectsExpenseWithIncomeCategory() = assertInsertRejected(
        expense(eur, 100, category = 15),
        ValidationReason.CATEGORY_TYPE_MISMATCH,
    )

    @Test
    fun insert_rejectsIncomeWithExpenseCategory() = assertInsertRejected(
        income(eur, 100).copy(categoryId = 1),
        ValidationReason.CATEGORY_TYPE_MISMATCH,
    )

    @Test
    fun insert_rejectsIncomeOrExpenseWithTargetAccount() {
        assertInsertRejected(
            expense(eur, 100).copy(targetAccountId = eur2),
            ValidationReason.UNEXPECTED_TARGET_ACCOUNT,
        )
        assertInsertRejected(
            income(eur, 100).copy(targetAccountId = eur2),
            ValidationReason.UNEXPECTED_TARGET_ACCOUNT,
        )
    }

    @Test
    fun insert_rejectsTransferWithCategory() = assertInsertRejected(
        transfer(from = eur, to = eur2, amount = 100).copy(categoryId = 1),
        ValidationReason.UNEXPECTED_CATEGORY,
    )

    @Test
    fun insert_rejectsTransferWithoutTargetAccount() = assertInsertRejected(
        transfer(from = eur, to = eur2, amount = 100).copy(targetAccountId = null),
        ValidationReason.MISSING_TARGET_ACCOUNT,
    )

    @Test
    fun insert_rejectsTransferToUnknownAccount() = assertInsertRejected(
        transfer(from = eur, to = 999, amount = 100),
        ValidationReason.MISSING_TARGET_ACCOUNT,
    )

    @Test
    fun insert_rejectsTransferToItsOwnAccount() = assertInsertRejected(
        transfer(from = eur, to = eur, amount = 100),
        ValidationReason.SAME_ACCOUNT_TRANSFER,
    )

    @Test
    fun insert_rejectsIncomeOrExpenseWithTargetAmount() {
        assertInsertRejected(
            expense(eur, 100).copy(targetAmountMinor = 100),
            ValidationReason.UNEXPECTED_TARGET_AMOUNT,
        )
        assertInsertRejected(
            income(eur, 100).copy(targetAmountMinor = 100),
            ValidationReason.UNEXPECTED_TARGET_AMOUNT,
        )
    }

    @Test
    fun insert_rejectsTransferWithNonPositiveTargetAmount() {
        assertInsertRejected(
            transfer(from = eur, to = usd, amount = 100, targetAmount = 0),
            ValidationReason.TARGET_AMOUNT_NOT_POSITIVE,
        )
        assertInsertRejected(
            transfer(from = eur, to = usd, amount = 100, targetAmount = -5),
            ValidationReason.TARGET_AMOUNT_NOT_POSITIVE,
        )
    }

    @Test
    fun insert_rejectsSameCurrencyTransferWithADifferentTargetAmount() = assertInsertRejected(
        transfer(from = eur, to = eur2, amount = 100, targetAmount = 101),
        ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH,
    )

    @Test
    fun insert_storesSameCurrencyTransferWithAnEqualTargetAmountAsNull() = runTest {
        val id = repo.insert(transfer(from = eur, to = eur2, amount = 100, targetAmount = 100))

        assertNull(repo.getById(id)!!.targetAmountMinor)
    }

    @Test
    fun insert_keepsTheTargetAmountOfACrossCurrencyTransferEvenWhenEqual() = runTest {
        val id = repo.insert(transfer(from = eur, to = usd, amount = 100, targetAmount = 100))

        assertEquals(100L, repo.getById(id)!!.targetAmountMinor)
    }

    @Test
    fun insert_rejectsANonZeroIdWithoutTouchingTheExistingRow() = runTest {
        val id = repo.insert(expense(eur, 100))
        val stored = repo.getById(id)!!

        listOf(id, 4242L).forEach { draftId ->
            try {
                repo.insert(expense(eur, 999).copy(id = draftId))
                fail("Expected IllegalArgumentException")
            } catch (expected: IllegalArgumentException) {
                // Expected; never an SQLiteConstraintException.
            }
        }
        assertEquals(stored, repo.getById(id))
        assertEquals(1L, db.countRows("transactions"))
    }

    @Test
    fun insert_rejectsCrossCurrencyTransferWithoutTargetAmount() = assertInsertRejected(
        transfer(from = eur, to = usd, amount = 100),
        ValidationReason.MISSING_TARGET_AMOUNT,
    )

    @Test
    fun insert_rejectsArchivedAccount() = runTest {
        accounts.archive(eur)
        expectInsertRejected(expense(eur, 100), ValidationReason.ACCOUNT_ARCHIVED)
        expectInsertRejected(transfer(from = eur, to = eur2, amount = 100), ValidationReason.ACCOUNT_ARCHIVED)
    }

    @Test
    fun insert_rejectsArchivedTargetAccount() = runTest {
        accounts.archive(eur2)
        expectInsertRejected(
            transfer(from = eur, to = eur2, amount = 100),
            ValidationReason.TARGET_ACCOUNT_ARCHIVED,
        )
    }

    @Test
    fun insert_rejectsArchivedCategory() = runTest {
        categories.archive(2)
        expectInsertRejected(expense(eur, 100, category = 2), ValidationReason.CATEGORY_ARCHIVED)
    }

    @Test
    fun everyValidationReason_isCoveredByAnInsertTest() {
        val covered = setOf(
            ValidationReason.AMOUNT_NOT_POSITIVE,
            ValidationReason.ACCOUNT_NOT_FOUND,
            ValidationReason.MISSING_CATEGORY,
            ValidationReason.CATEGORY_TYPE_MISMATCH,
            ValidationReason.UNEXPECTED_TARGET_ACCOUNT,
            ValidationReason.UNEXPECTED_CATEGORY,
            ValidationReason.MISSING_TARGET_ACCOUNT,
            ValidationReason.SAME_ACCOUNT_TRANSFER,
            ValidationReason.UNEXPECTED_TARGET_AMOUNT,
            ValidationReason.TARGET_AMOUNT_NOT_POSITIVE,
            ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH,
            ValidationReason.MISSING_TARGET_AMOUNT,
            ValidationReason.ACCOUNT_ARCHIVED,
            ValidationReason.TARGET_ACCOUNT_ARCHIVED,
            ValidationReason.CATEGORY_ARCHIVED,
        )
        assertEquals(ValidationReason.entries.toSet(), covered)
    }

    // endregion

    // region insert and update

    @Test
    fun insert_stampsCreatedAtFromTheClockAndStoresEveryField() = runTest {
        val id = repo.insert(
            transfer(from = eur, to = usd, amount = 50_00, targetAmount = 54_00).copy(note = "FX"),
        )

        val stored = repo.getById(id)!!
        assertEquals(DbTestSupport.NOW.toEpochMilli(), stored.createdAtUtc)
        assertEquals(TransactionType.TRANSFER, stored.type)
        assertEquals(50_00L, stored.amountMinor)
        assertEquals(eur, stored.accountId)
        assertEquals(usd, stored.targetAccountId)
        assertEquals(54_00L, stored.targetAmountMinor)
        assertNull(stored.categoryId)
        assertEquals("FX", stored.note)
    }

    @Test
    fun insert_keepsAnExplicitCreatedAt() = runTest {
        val id = repo.insert(expense(eur, 100).copy(createdAtUtc = 42))

        assertEquals(42L, repo.getById(id)!!.createdAtUtc)
    }

    @Test
    fun update_keepsTheStoredCreatedAt() = runTest {
        val id = repo.insert(expense(eur, 100))
        clock.advanceMillis(60_000)

        repo.update(repo.getById(id)!!.copy(amountMinor = 250, note = "edited", createdAtUtc = 999))

        val stored = repo.getById(id)!!
        assertEquals(DbTestSupport.NOW.toEpochMilli(), stored.createdAtUtc)
        assertEquals(250L, stored.amountMinor)
        assertEquals("edited", stored.note)
    }

    @Test
    fun update_canTurnAnExpenseIntoATransfer() = runTest {
        val id = repo.insert(expense(eur, 100))

        repo.update(
            repo.getById(id)!!.copy(type = TransactionType.TRANSFER, categoryId = null, targetAccountId = eur2),
        )

        val stored = repo.getById(id)!!
        assertEquals(TransactionType.TRANSFER, stored.type)
        assertEquals(eur2, stored.targetAccountId)
        assertNull(stored.categoryId)
    }

    @Test
    fun update_ofAMissingRow_throwsIllegalStateException() = runTest {
        try {
            repo.update(expense(eur, 100).copy(id = 12345))
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
        assertEquals(0L, db.countRows("transactions"))
    }

    @Test
    fun update_rejectsNonPositiveAmountAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.AMOUNT_NOT_POSITIVE) { it.copy(amountMinor = 0) }

    @Test
    fun update_rejectsCategoryTypeMismatchAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.CATEGORY_TYPE_MISMATCH) { it.copy(categoryId = 16) }

    @Test
    fun update_rejectsSameAccountTransferAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.SAME_ACCOUNT_TRANSFER) {
            it.copy(type = TransactionType.TRANSFER, categoryId = null, targetAccountId = it.accountId)
        }

    @Test
    fun update_rejectsUnknownAccountAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.ACCOUNT_NOT_FOUND) { it.copy(accountId = 999) }

    @Test
    fun update_rejectsCrossCurrencyTransferWithoutTargetAmountAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.MISSING_TARGET_AMOUNT) {
            it.copy(type = TransactionType.TRANSFER, categoryId = null, targetAccountId = usd)
        }

    @Test
    fun update_rejectsSameCurrencyTargetAmountMismatchAndKeepsTheStoredRow() =
        assertUpdateRejected(ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH) {
            it.copy(
                type = TransactionType.TRANSFER,
                categoryId = null,
                targetAccountId = eur2,
                targetAmountMinor = 1,
            )
        }

    @Test
    fun update_allowsEditingATransactionWhoseReferencesWereArchivedLater() = runTest {
        val expenseId = repo.insert(expense(eur, 100, category = 2))
        val transferId = repo.insert(transfer(from = eur, to = eur2, amount = 100))
        accounts.archive(eur)
        accounts.archive(eur2)
        categories.archive(2)

        repo.update(repo.getById(expenseId)!!.copy(note = "old expense"))
        repo.update(repo.getById(transferId)!!.copy(note = "old transfer", amountMinor = 150))

        assertEquals("old expense", repo.getById(expenseId)!!.note)
        assertEquals(150L, repo.getById(transferId)!!.amountMinor)
    }

    @Test
    fun update_rejectsMovingOntoAnArchivedAccountAndKeepsTheStoredRow() = runTest {
        accounts.archive(eur2)
        expectUpdateRejected(ValidationReason.ACCOUNT_ARCHIVED) { it.copy(accountId = eur2) }
    }

    @Test
    fun update_rejectsMovingOntoAnArchivedTargetAccountAndKeepsTheStoredRow() = runTest {
        accounts.archive(eur2)
        expectUpdateRejected(ValidationReason.TARGET_ACCOUNT_ARCHIVED) {
            it.copy(type = TransactionType.TRANSFER, categoryId = null, targetAccountId = eur2)
        }
    }

    @Test
    fun update_rejectsMovingOntoAnArchivedCategoryAndKeepsTheStoredRow() = runTest {
        categories.archive(3)
        expectUpdateRejected(ValidationReason.CATEGORY_ARCHIVED) { it.copy(categoryId = 3) }
    }

    @Test
    fun update_storesSameCurrencyTransferWithAnEqualTargetAmountAsNull() = runTest {
        val id = repo.insert(transfer(from = eur, to = eur2, amount = 100))

        repo.update(repo.getById(id)!!.copy(amountMinor = 250, targetAmountMinor = 250))

        val stored = repo.getById(id)!!
        assertEquals(250L, stored.amountMinor)
        assertNull(stored.targetAmountMinor)
    }

    @Test
    fun update_editingTheAmountOfAStoredSameCurrencyTransfer_keepsTargetAmountNull() = runTest {
        val id = repo.insert(transfer(from = eur, to = eur2, amount = 100, targetAmount = 100))
        assertNull(repo.getById(id)!!.targetAmountMinor)

        repo.update(repo.getById(id)!!.copy(amountMinor = 175))

        val stored = repo.getById(id)!!
        assertEquals(175L, stored.amountMinor)
        assertNull(stored.targetAmountMinor)
    }

    @Test
    fun deleteById_reportsWhetherARowWasDeleted() = runTest {
        val id = repo.insert(expense(eur, 100))

        assertTrue(repo.deleteById(id))
        assertFalse(repo.deleteById(id))
        assertNull(repo.getById(id))
    }

    @Test
    fun restoreDeleted_writesTheRowBackWithItsIdAndCreatedAt() = runTest {
        clock.advanceMillis(5_000)
        val id = repo.insert(expense(eur, 100, category = 2).copy(note = "lunch"))
        repo.insert(expense(eur, 200)) // Takes the next id, so a fresh insert could not reuse it.
        val deleted = repo.getById(id)!!
        repo.deleteById(id)
        clock.advanceMillis(60_000)

        assertEquals(id, repo.restoreDeleted(deleted))

        assertEquals(deleted, repo.getById(id))
        assertEquals(2L, db.countRows("transactions"))
    }

    @Test
    fun restoreDeleted_acceptsTheArchivedReferencesTheRowAlreadyHad() = runTest {
        val expenseId = repo.insert(expense(eur, 100, category = 2))
        val transferId = repo.insert(transfer(from = eur, to = eur2, amount = 100))
        val expense = repo.getById(expenseId)!!
        val transfer = repo.getById(transferId)!!
        repo.deleteById(expenseId)
        repo.deleteById(transferId)
        accounts.archive(eur)
        accounts.archive(eur2)
        categories.archive(2)

        repo.restoreDeleted(expense)
        repo.restoreDeleted(transfer)

        assertEquals(expense, repo.getById(expenseId))
        assertEquals(transfer, repo.getById(transferId))
    }

    @Test
    fun restoreDeleted_twice_throwsIllegalStateException_andKeepsOneRow() = runTest {
        val id = repo.insert(expense(eur, 100))
        val deleted = repo.getById(id)!!
        repo.deleteById(id)
        repo.restoreDeleted(deleted)

        try {
            repo.restoreDeleted(deleted)
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
        assertEquals(1L, db.countRows("transactions"))
    }

    @Test
    fun restoreDeleted_stillRejectsWhatIsInvalidNow() = runTest {
        val id = repo.insert(expense(eur, 100, category = 2))
        val deleted = repo.getById(id)!!
        repo.deleteById(id)

        try {
            repo.restoreDeleted(deleted.copy(amountMinor = 0))
            fail("Expected InvalidTransactionException")
        } catch (expected: InvalidTransactionException) {
            assertEquals(ValidationReason.AMOUNT_NOT_POSITIVE, expected.reason)
        }
        try {
            repo.restoreDeleted(deleted.copy(id = 0))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected: never stored.
        }
        assertEquals(0L, db.countRows("transactions"))
    }

    // endregion

    // region feed

    @Test
    fun feed_isOrderedByDateDescThenCreatedAtDesc() = runTest {
        val d1 = day(2026, 12, 1)
        val d2 = day(2026, 12, 2)
        val olderOnDay2 = repo.insert(expense(eur, 1, date = d2).copy(createdAtUtc = 1_000))
        val day1 = repo.insert(expense(eur, 2, date = d1).copy(createdAtUtc = 9_000))
        val newerOnDay2 = repo.insert(expense(eur, 3, date = d2).copy(createdAtUtc = 5_000))
        val newestDay = repo.insert(income(eur, 4, date = day(2026, 12, 3)).copy(createdAtUtc = 1))

        val ids = repo.observeFeed().first().map { it.transaction.id }

        assertEquals(listOf(newestDay, newerOnDay2, olderOnDay2, day1), ids)
    }

    @Test
    fun feed_breaksTiesOfDateAndCreatedAtByIdDesc() = runTest {
        val d = day(2026, 12, 5)
        val first = repo.insert(expense(eur, 1, date = d).copy(createdAtUtc = 7_000))
        val second = repo.insert(income(eur, 2, date = d).copy(createdAtUtc = 7_000))
        val third = repo.insert(expense(eur, 3, date = d).copy(createdAtUtc = 7_000))

        val ids = repo.observeFeed().first().map { it.transaction.id }

        assertEquals(listOf(third, second, first), ids)
    }

    @Test
    fun feed_joinsAccountTargetAccountAndCategoryDetails() = runTest {
        val expenseId = repo.insert(expense(eur, 100, category = 2, date = day(2026, 12, 2)))
        val transferId = repo.insert(transfer(from = eur, to = usd, amount = 100, targetAmount = 110))

        val feed = repo.observeFeed().first().associateBy { it.transaction.id }

        val expenseRow = feed.getValue(expenseId)
        assertEquals("Euro card", expenseRow.accountName)
        assertNull(expenseRow.targetAccountName)
        assertEquals("Dining", expenseRow.categoryName)
        assertEquals("ic_dining", expenseRow.categoryIconKey)
        assertEquals(0xFFFF9800, expenseRow.categoryColorHex)

        val transferRow = feed.getValue(transferId)
        assertEquals("Euro card", transferRow.accountName)
        assertEquals("Dollar card", transferRow.targetAccountName)
        assertNull(transferRow.categoryName)
        assertNull(transferRow.categoryIconKey)
        assertNull(transferRow.categoryColorHex)
        assertEquals(110L, transferRow.transaction.targetAmountMinor)
    }

    // endregion

    // region monthly expenses by category (specification section 5.2)

    @Test
    fun monthlyExpenses_excludeTransfersAndIncomeAndFilterByCurrencyAndInclusiveRange() = runTest {
        val start = day(2026, 12, 1)
        val end = day(2026, 12, 31)
        repo.insert(expense(eur, 1_000, category = 1, date = start))
        repo.insert(expense(eur2, 500, category = 1, date = end))
        repo.insert(expense(eur, 3_000, category = 2, date = day(2026, 12, 15)))
        // Outside the range.
        repo.insert(expense(eur, 777, category = 1, date = day(2026, 11, 30)))
        repo.insert(expense(eur, 888, category = 2, date = day(2027, 1, 1)))
        // Another currency.
        repo.insert(expense(usd, 9_999, category = 1, date = day(2026, 12, 10)))
        // Not expenses.
        repo.insert(income(eur, 50_000, date = day(2026, 12, 5)))
        repo.insert(transfer(from = eur, to = eur2, amount = 20_000, date = day(2026, 12, 5)))
        repo.insert(transfer(from = eur, to = usd, amount = 20_000, targetAmount = 21_000))

        val eurRows = repo.observeMonthlyExpensesByCategory("EUR", start, end).first()

        assertEquals(listOf(2L, 1L), eurRows.map { it.categoryId })
        assertEquals(listOf(3_000L, 1_500L), eurRows.map { it.totalMinor })
        assertEquals(listOf("Dining", "Groceries"), eurRows.map { it.categoryName })
        assertEquals(listOf("ic_dining", "ic_groceries"), eurRows.map { it.iconKey })
        assertEquals(listOf(0xFFFF9800, 0xFF4CAF50), eurRows.map { it.colorHex })

        val usdRows = repo.observeMonthlyExpensesByCategory("USD", start, end).first()
        assertEquals(listOf(1L to 9_999L), usdRows.map { it.categoryId to it.totalMinor })

        assertTrue(repo.observeMonthlyExpensesByCategory("GBP", start, end).first().isEmpty())
    }

    @Test
    fun monthlyExpenses_singleDayRangeIsInclusive() = runTest {
        val d = day(2026, 12, 12)
        repo.insert(expense(eur, 100, category = 3, date = d))
        repo.insert(expense(eur, 100, category = 3, date = d - 1))
        repo.insert(expense(eur, 100, category = 3, date = d + 1))

        val rows = repo.observeMonthlyExpensesByCategory("EUR", d, d).first()

        assertEquals(listOf(3L to 100L), rows.map { it.categoryId to it.totalMinor })
    }

    // endregion

    private fun assertInsertRejected(draft: Transaction, reason: ValidationReason) = runTest {
        expectInsertRejected(draft, reason)
    }

    private suspend fun expectInsertRejected(draft: Transaction, reason: ValidationReason) {
        val before = db.countRows("transactions")
        try {
            repo.insert(draft)
            fail("Expected InvalidTransactionException($reason)")
        } catch (error: InvalidTransactionException) {
            assertEquals(reason, error.reason)
        }
        assertEquals(before, db.countRows("transactions"))
    }

    private fun assertUpdateRejected(
        reason: ValidationReason,
        change: (Transaction) -> Transaction,
    ) = runTest { expectUpdateRejected(reason, change) }

    /** Inserts an expense on the active Euro card, then expects [change] to be rejected. */
    private suspend fun expectUpdateRejected(
        reason: ValidationReason,
        change: (Transaction) -> Transaction,
    ) {
        val id = repo.insert(expense(eur, 100))
        val original = repo.getById(id)!!

        try {
            repo.update(change(original))
            fail("Expected InvalidTransactionException($reason)")
        } catch (error: InvalidTransactionException) {
            assertEquals(reason, error.reason)
        }
        assertEquals(original, repo.getById(id))
        assertEquals(1L, db.countRows("transactions"))
    }
}
