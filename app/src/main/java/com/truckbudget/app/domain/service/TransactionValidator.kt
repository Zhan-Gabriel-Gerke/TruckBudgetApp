package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.Account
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

    /** The draft's own account is archived (and, on update, differs from the stored one). */
    ACCOUNT_ARCHIVED,

    /** An income or expense draft has no `category_id`, or that category does not exist. */
    MISSING_CATEGORY,

    /** The category is archived (and, on update, differs from the stored one). */
    CATEGORY_ARCHIVED,

    /** The category's `type` differs from the transaction's `type`. */
    CATEGORY_TYPE_MISMATCH,

    /** An income or expense draft names a target account. */
    UNEXPECTED_TARGET_ACCOUNT,

    /** An income or expense draft carries a `target_amount_minor`. */
    UNEXPECTED_TARGET_AMOUNT,

    /** A transfer names a category. */
    UNEXPECTED_CATEGORY,

    /** A transfer has no `target_account_id`, or that account does not exist. */
    MISSING_TARGET_ACCOUNT,

    /** A transfer targets its own account. */
    SAME_ACCOUNT_TRANSFER,

    /** A transfer's target account is archived (and, on update, differs from the stored one). */
    TARGET_ACCOUNT_ARCHIVED,

    /** A transfer's `target_amount_minor` is present but not strictly greater than 0. */
    TARGET_AMOUNT_NOT_POSITIVE,

    /**
     * A transfer between accounts of the same currency has a `target_amount_minor` that is
     * neither `null` nor equal to `amount_minor`.
     */
    TARGET_AMOUNT_CURRENCY_MISMATCH,

    /** A transfer between accounts of different currencies has no `target_amount_minor`. */
    MISSING_TARGET_AMOUNT,
}

/** The outcome of [TransactionValidator.validate]. */
sealed interface ValidationResult {
    data object Valid : ValidationResult

    data class Invalid(val reason: ValidationReason) : ValidationResult
}

/**
 * Holds the strict transaction rules of the specification. Pure Kotlin; it only looks at the
 * draft and at the rows the caller loaded.
 */
object TransactionValidator {

    /**
     * Validates [draft]. Rules are checked in the order of [ValidationReason]'s groups: amount,
     * own account, then the income/expense or transfer rules.
     *
     * @param account The row of the draft's `account_id`, or `null` if there is none.
     * @param category The row of the draft's `category_id`, or `null` if there is none.
     * @param targetAccount The row of the draft's `target_account_id`, or `null` if there is
     *   none. Its currency, compared with [account]'s, decides the transfer amount rules.
     * @param existing The stored transaction when [draft] updates one, `null` for an insert. An
     *   archived account, target account or category is accepted only when it equals the value
     *   already stored in [existing].
     * @return [ValidationResult.Valid], or [ValidationResult.Invalid] with the first rule broken.
     */
    fun validate(
        draft: Transaction,
        account: Account?,
        category: Category?,
        targetAccount: Account?,
        existing: Transaction? = null,
    ): ValidationResult {
        if (draft.amountMinor <= 0) return invalid(ValidationReason.AMOUNT_NOT_POSITIVE)
        if (account == null || account.id != draft.accountId) {
            return invalid(ValidationReason.ACCOUNT_NOT_FOUND)
        }
        if (account.isArchived && existing?.accountId != draft.accountId) {
            return invalid(ValidationReason.ACCOUNT_ARCHIVED)
        }

        return when (draft.type) {
            TransactionType.INCOME,
            TransactionType.EXPENSE,
            -> validateCategorized(draft, category, existing)

            TransactionType.TRANSFER -> validateTransfer(draft, account, targetAccount, existing)
        }
    }

    private fun validateCategorized(
        draft: Transaction,
        category: Category?,
        existing: Transaction?,
    ): ValidationResult {
        val categoryId = draft.categoryId
            ?: return invalid(ValidationReason.MISSING_CATEGORY)
        if (category == null || category.id != categoryId) {
            return invalid(ValidationReason.MISSING_CATEGORY)
        }
        if (category.isArchived && existing?.categoryId != categoryId) {
            return invalid(ValidationReason.CATEGORY_ARCHIVED)
        }
        val expectedType = if (draft.type == TransactionType.INCOME) {
            CategoryType.INCOME
        } else {
            CategoryType.EXPENSE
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

    private fun validateTransfer(
        draft: Transaction,
        account: Account,
        targetAccount: Account?,
        existing: Transaction?,
    ): ValidationResult {
        if (draft.categoryId != null) return invalid(ValidationReason.UNEXPECTED_CATEGORY)
        val targetAccountId = draft.targetAccountId
            ?: return invalid(ValidationReason.MISSING_TARGET_ACCOUNT)
        if (targetAccount == null || targetAccount.id != targetAccountId) {
            return invalid(ValidationReason.MISSING_TARGET_ACCOUNT)
        }
        if (targetAccountId == draft.accountId) {
            return invalid(ValidationReason.SAME_ACCOUNT_TRANSFER)
        }
        if (targetAccount.isArchived && existing?.targetAccountId != targetAccountId) {
            return invalid(ValidationReason.TARGET_ACCOUNT_ARCHIVED)
        }
        val targetAmountMinor = draft.targetAmountMinor
        if (targetAmountMinor != null && targetAmountMinor <= 0) {
            return invalid(ValidationReason.TARGET_AMOUNT_NOT_POSITIVE)
        }
        if (account.currencyCode == targetAccount.currencyCode) {
            if (targetAmountMinor != null && targetAmountMinor != draft.amountMinor) {
                return invalid(ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH)
            }
        } else if (targetAmountMinor == null) {
            return invalid(ValidationReason.MISSING_TARGET_AMOUNT)
        }
        return ValidationResult.Valid
    }

    private fun invalid(reason: ValidationReason) = ValidationResult.Invalid(reason)
}
