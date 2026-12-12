package com.truckbudget.app.domain.service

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

    private val expense = Transaction(type = TransactionType.EXPENSE, amountMinor = 100, accountId = 1, categoryId = 1, dateEpochDay = 0)
    private val income = Transaction(type = TransactionType.INCOME, amountMinor = 100, accountId = 1, categoryId = 15, dateEpochDay = 0)
    private val transfer = Transaction(type = TransactionType.TRANSFER, amountMinor = 100, accountId = 1, targetAccountId = 2, dateEpochDay = 0)

    @Test
    fun validDrafts_areAccepted() {
        assertValid(expense, category = groceries)
        assertValid(income, category = salary)
        assertValid(transfer, targetAccountExists = true)
        assertValid(transfer.copy(targetAmountMinor = 110), targetAccountExists = true)
        assertValid(expense.copy(amountMinor = 1), category = groceries)
        assertValid(expense.copy(amountMinor = Long.MAX_VALUE), category = groceries)
    }

    @Test
    fun nonPositiveAmount_isRejectedFirst() {
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, expense.copy(amountMinor = 0), category = groceries)
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, income.copy(amountMinor = -1), category = salary)
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, transfer.copy(amountMinor = Long.MIN_VALUE), targetAccountExists = true)
        // The amount is checked before anything else.
        assertInvalid(ValidationReason.AMOUNT_NOT_POSITIVE, expense.copy(amountMinor = 0, categoryId = null), accountExists = false)
    }

    @Test
    fun missingAccount_isRejected() {
        assertInvalid(ValidationReason.ACCOUNT_NOT_FOUND, expense, accountExists = false, category = groceries)
        assertInvalid(ValidationReason.ACCOUNT_NOT_FOUND, transfer, accountExists = false, targetAccountExists = true)
    }

    @Test
    fun missingCategory_isRejected() {
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense.copy(categoryId = null), category = groceries)
        assertInvalid(ValidationReason.MISSING_CATEGORY, income.copy(categoryId = null))
        // The id refers to no loaded category.
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense, category = null)
        // The loaded category is a different row from the one the draft names.
        assertInvalid(ValidationReason.MISSING_CATEGORY, expense.copy(categoryId = 2), category = groceries)
    }

    @Test
    fun categoryTypeMismatch_isRejected() {
        assertInvalid(ValidationReason.CATEGORY_TYPE_MISMATCH, expense.copy(categoryId = 15), category = salary)
        assertInvalid(ValidationReason.CATEGORY_TYPE_MISMATCH, income.copy(categoryId = 1), category = groceries)
    }

    @Test
    fun targetAccountOnIncomeOrExpense_isRejected() {
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_ACCOUNT, expense.copy(targetAccountId = 2), category = groceries, targetAccountExists = true)
        assertInvalid(ValidationReason.UNEXPECTED_TARGET_ACCOUNT, income.copy(targetAccountId = 2), category = salary, targetAccountExists = true)
    }

    @Test
    fun categoryOnTransfer_isRejected() {
        assertInvalid(ValidationReason.UNEXPECTED_CATEGORY, transfer.copy(categoryId = 1), category = groceries, targetAccountExists = true)
    }

    @Test
    fun transferWithoutExistingTarget_isRejected() {
        assertInvalid(ValidationReason.MISSING_TARGET_ACCOUNT, transfer.copy(targetAccountId = null))
        assertInvalid(ValidationReason.MISSING_TARGET_ACCOUNT, transfer, targetAccountExists = false)
    }

    @Test
    fun transferToItsOwnAccount_isRejected() {
        assertInvalid(ValidationReason.SAME_ACCOUNT_TRANSFER, transfer.copy(targetAccountId = 1), targetAccountExists = true)
    }

    private fun assertValid(
        draft: Transaction,
        accountExists: Boolean = true,
        category: Category? = null,
        targetAccountExists: Boolean = false,
    ) {
        assertEquals(
            ValidationResult.Valid,
            TransactionValidator.validate(draft, accountExists, category, targetAccountExists),
        )
    }

    private fun assertInvalid(
        reason: ValidationReason,
        draft: Transaction,
        accountExists: Boolean = true,
        category: Category? = null,
        targetAccountExists: Boolean = false,
    ) {
        assertEquals(
            ValidationResult.Invalid(reason),
            TransactionValidator.validate(draft, accountExists, category, targetAccountExists),
        )
    }
}
