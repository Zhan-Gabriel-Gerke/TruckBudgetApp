package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType

/** Every rule a transaction draft must satisfy. */
enum class ValidationReason {
    /** `amount_minor` is not strictly greater than 0. */
    AMOUNT_NOT_POSITIVE,

    /** The draft's own account does not exist. */
    ACCOUNT_NOT_FOUND,

    /** An income or expense draft has no `category_id`. */
    MISSING_CATEGORY,

    /** The category's `type` differs from the transaction's `type`. */
    CATEGORY_TYPE_MISMATCH,

    /** An income or expense draft names a target account. */
    UNEXPECTED_TARGET_ACCOUNT,

    /** A transfer names a category. */
    UNEXPECTED_CATEGORY,

    /** A transfer has no `target_account_id`, or that account does not exist. */
    MISSING_TARGET_ACCOUNT,

    /** A transfer targets its own account. */
    SAME_ACCOUNT_TRANSFER,

    /** An income or expense draft carries a `target_amount_minor`. */
    UNEXPECTED_TARGET_AMOUNT,

    /** A transfer's `target_amount_minor` is present but not strictly greater than 0. */
    TARGET_AMOUNT_NOT_POSITIVE,
}

/** The outcome of [TransactionValidator.validate]. */
sealed interface ValidationResult {
    data object Valid : ValidationResult

    data class Invalid(val reason: ValidationReason) : ValidationResult
}

/**
 * Holds the strict transaction rules of the specification. Pure Kotlin; it only looks at the
 * draft and at the facts the caller loaded.
 */
object TransactionValidator {

    /**
     * Validates [draft].
     *
     * @param accountExists Whether the draft's own account exists.
     * @param category The category the draft's `category_id` refers to, or `null` if there is
     *   no such row.
     * @param targetAccountExists Whether the draft's `target_account_id` refers to an account.
     * @return [ValidationResult.Valid], or [ValidationResult.Invalid] with the first rule broken.
     */
    fun validate(
        draft: Transaction,
        accountExists: Boolean,
        category: Category?,
        targetAccountExists: Boolean,
    ): ValidationResult {
        if (draft.amountMinor <= 0) return invalid(ValidationReason.AMOUNT_NOT_POSITIVE)
        if (!accountExists) return invalid(ValidationReason.ACCOUNT_NOT_FOUND)

        return when (draft.type) {
            TransactionType.INCOME,
            TransactionType.EXPENSE,
            -> validateCategorized(draft, category)

            TransactionType.TRANSFER -> validateTransfer(draft, targetAccountExists)
        }
    }

    private fun validateCategorized(draft: Transaction, category: Category?): ValidationResult {
        val categoryId = draft.categoryId
            ?: return invalid(ValidationReason.MISSING_CATEGORY)
        if (category == null || category.id != categoryId) {
            return invalid(ValidationReason.MISSING_CATEGORY)
        }
        val expectedType = when (draft.type) {
            TransactionType.INCOME -> CategoryType.INCOME
            TransactionType.EXPENSE -> CategoryType.EXPENSE
            TransactionType.TRANSFER -> return invalid(ValidationReason.UNEXPECTED_CATEGORY)
        }
        if (category.type != expectedType) {
            return invalid(ValidationReason.CATEGORY_TYPE_MISMATCH)
        }
        if (draft.targetAccountId != null) {
            return invalid(ValidationReason.UNEXPECTED_TARGET_ACCOUNT)
        }
        if (draft.targetAmountMinor != null) {
            return invalid(ValidationReason.UNEXPECTED_TARGET_AMOUNT)
        }
        return ValidationResult.Valid
    }

    private fun validateTransfer(draft: Transaction, targetAccountExists: Boolean): ValidationResult {
        if (draft.categoryId != null) return invalid(ValidationReason.UNEXPECTED_CATEGORY)
        val targetAccountId = draft.targetAccountId
            ?: return invalid(ValidationReason.MISSING_TARGET_ACCOUNT)
        if (!targetAccountExists) return invalid(ValidationReason.MISSING_TARGET_ACCOUNT)
        if (targetAccountId == draft.accountId) {
            return invalid(ValidationReason.SAME_ACCOUNT_TRANSFER)
        }
        val targetAmountMinor = draft.targetAmountMinor
        if (targetAmountMinor != null && targetAmountMinor <= 0) {
            return invalid(ValidationReason.TARGET_AMOUNT_NOT_POSITIVE)
        }
        return ValidationResult.Valid
    }

    private fun invalid(reason: ValidationReason) = ValidationResult.Invalid(reason)
}
