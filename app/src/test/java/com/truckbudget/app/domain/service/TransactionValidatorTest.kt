package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.Account
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure JVM tests of the rules in specification section 6.2. */
class TransactionValidatorTest {

    private val groceries = Category(id = 1, name = "Groceries", type = CategoryType.EXPENSE, iconKey = "ic_groceries", colorHex = 0)
    private val salary = Category(id = 15, name = "Salary", type = CategoryType.INCOME, iconKey = "ic_salary", colorHex = 0)

    private val eur1 = Account(id = 1, name = "Card", type = AccountType.CARD, currencyCode = "EUR")
    private val eur2 = Account(id = 2, name = "Cash", type = AccountType.CASH, currencyCode = "EUR")
    private val usd3 = Account(id = 3, name = "Dollars", type = AccountType.CARD, currencyCode = "USD")

    private val expense = Transaction(type = TransactionType.EXPENSE, amountMinor = 100, accountId = 1, categoryId = 1, dateEpochDay = 0)
    private val income = Transaction(type = TransactionType.INCOME, amountMinor = 100, accountId = 1, categoryId = 15, dateEpochDay = 0)
    private val transfer = Transaction(type = TransactionType.TRANSFER, amountMinor = 100, accountId = 1, targetAccountId = 2, dateEpochDay = 0)
    private val fxTransfer = transfer.copy(targetAccountId = 3, targetAmountMinor = 110)

    @Test
    fun validDrafts_areAccepted() {
        assertValid(expense, category = groceries)
        assertValid(income, category = salary)
        assertValid(transfer, target = eur2)
        assertValid(transfer.copy(targetAmountMinor = 100), target = eur2)
        assertValid(fxTransfer, target = usd3)
        assertValid(expense.copy(amountMinor = 1), category = groceries)
        assertValid(expense.copy(amountMinor = Long.MAX_VALUE), category = groceries)
    }

    @Test
    fun nonPositiveAmount_isRejectedFirst() {
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, expense.copy(amountMinor = 0), category = groceries)
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, income.copy(amountMinor = -1), category = salary)
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, transfer.copy(amountMinor = Long.MIN_VALUE), target = eur2)
        // The amount is checked before anything else.
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, expense.copy(amountMinor = 0, categoryId = null), account = null)
    }

    @Test
    fun missingAccount_isRejected() {
        assertInvalid(ValidationReason.ACCOUNT_NOT_FOUND, expense, account = null, category = groceries)
        assertInvalid(ValidationReason.ACCOUNT_NOT_FOUND, transfer, account = null, target = eur2)
        // The loaded account is a different row from the one the draft names.
        assertInvalid(ValidationReason.ACCOUNT_NOT_FOUND, expense, account = eur2, category = groceries)
    }

    @Test
    fun archivedAccount_isRejectedOnInsertAndOnUpdateWhenChanged() {
        val archived = eur1.copy(isArchived = true)
        assertInvalid(ValidationReason.ACCOUNT_ARCHIVED, expense, account = archived, category = groceries)
        // The stored row used another account: moving onto an archived account is rejected.
        assertInvalid(
            ValidationReason.ACCOUNT_ARCHIVED,
            expense,
            account = archived,
            category = groceries,
            existing = expense.copy(accountId = 2),
        )
        // Unchanged archived account: editing the old transaction is allowed.
        assertValid(expense.copy(note = "edited"), account = archived, category = groceries, existing = expense)
    }

    @Test
    fun missingCategory_isRejected() {
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense.copy(categoryId = null), category = groceries)
        assertInvalid(ValidationReason.MISSING_CATEGORY, income.copy(categoryId = null))
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense, category = null)
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense.copy(categoryId = 2), category = groceries)
    }

    @Test
    fun archivedCategory_isRejectedOnInsertAndOnUpdateWhenChanged() {
        val archived = groceries.copy(isArchived = true)
        assertInvalid(ValidationReason.CATEGORY_ARCHIVED, expense, category = archived)
        assertInvalid(
            ValidationReason.CATEGORY_ARCHIVED,
            expense,
            category = archived,
            existing = expense.copy(categoryId = 2),
        )
        assertValid(expense.copy(amountMinor = 5), category = archived, existing = expense)
    }

    @Test
    fun categoryTypeMismatch_isRejected() {
        assertInvalid(ValidationReason.CATEGORY_TYPE_MISMATCH, expense.copy(categoryId = 15), category = salary)
        assertInvalid(ValidationReason.CATEGORY_TYPE_MISMATCH, income.copy(categoryId = 1), category = groceries)
    }

    @Test
    fun targetAccountOnIncomeOrExpense_isRejected() {
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_ACCOUNT, expense.copy(targetAccountId = 2), category = groceries, target = eur2)
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_ACCOUNT, income.copy(targetAccountId = 2), category = salary, target = eur2)
    }

    @Test
    fun targetAmountOnIncomeOrExpense_isRejected() {
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_AMOUNT, expense.copy(targetAmountMinor = 100), category = groceries)
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_AMOUNT, income.copy(targetAmountMinor = 1), category = salary)
    }

    @Test
    fun categoryOnTransfer_isRejected() {
        assertInvalid(ValidationReason.UNEXPECTED_CATEGORY, transfer.copy(categoryId = 1), category = groceries, target = eur2)
    }

    @Test
    fun transferWithoutExistingTarget_isRejected() {
        assertInvalid(ValidationReason.MISSING_TARGET_ACCOUNT, transfer.copy(targetAccountId = null))
        assertInvalid(ValidationReason.MISSING_TARGET_ACCOUNT, transfer, target = null)
        assertInvalid(ValidationReason.MISSING_TARGET_ACCOUNT, transfer, target = usd3)
    }

    @Test
    fun transferToItsOwnAccount_isRejected() {
        assertInvalid(ValidationReason.SAME_ACCOUNT_TRANSFER, transfer.copy(targetAccountId = 1), target = eur1)
    }

    @Test
    fun archivedTargetAccount_isRejectedOnInsertAndOnUpdateWhenChanged() {
        val archived = eur2.copy(isArchived = true)
        assertInvalid(ValidationReason.TARGET_ACCOUNT_ARCHIVED, transfer, target = archived)
        assertInvalid(
            ValidationReason.TARGET_ACCOUNT_ARCHIVED,
            transfer,
            target = archived,
            existing = transfer.copy(targetAccountId = 3),
        )
        assertValid(transfer.copy(note = "edited"), target = archived, existing = transfer)
    }

    @Test
    fun nonPositiveTargetAmount_isRejected() {
        assertInvalid(ValidationReason.TARGET_AMOUNT_NOT_POSITIVE, fxTransfer.copy(targetAmountMinor = 0), target = usd3)
        assertInvalid(ValidationReason.TARGET_AMOUNT_NOT_POSITIVE, transfer.copy(targetAmountMinor = -1), target = eur2)
    }

    @Test
    fun sameCurrencyTransfer_withADifferentTargetAmount_isRejected() {
        assertInvalid(ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH, transfer.copy(targetAmountMinor = 110), target = eur2)
        assertInvalid(ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH, transfer.copy(targetAmountMinor = 99), target = eur2)
    }

    @Test
    fun crossCurrencyTransfer_withoutTargetAmount_isRejected() {
        assertInvalid(ValidationReason.MISSING_TARGET_AMOUNT, fxTransfer.copy(targetAmountMinor = null), target = usd3)
    }

    private fun assertValid(
        draft: Transaction,
        account: Account? = eur1,
        category: Category? = null,
        target: Account? = null,
        existing: Transaction? = null,
    ) {
        assertEquals(
            ValidationResult.Valid,
            TransactionValidator.validate(draft, account, category, target, existing),
        )
    }

    private fun assertInvalid(
        reason: ValidationReason,
        draft: Transaction,
        account: Account? = eur1,
        category: Category? = null,
        target: Account? = null,
        existing: Transaction? = null,
    ) {
        assertEquals(
            ValidationResult.Invalid(reason),
            TransactionValidator.validate(draft, account, category, target, existing),
        )
    }
}
