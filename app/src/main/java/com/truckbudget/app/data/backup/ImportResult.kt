package com.truckbudget.app.data.backup

import com.truckbudget.app.domain.service.ValidationReason

/** The number of rows of each table written by an export or replaced in by an import. */
data class BackupCounts(
    val accounts: Int,
    val categories: Int,
    val transactions: Int,
    val monthlyBudgets: Int,
    val recurringRules: Int,
)

/** The outcome of [BackupService.import]. Every [Failure] leaves the database untouched. */
sealed interface ImportResult {

    /** The database now holds exactly the file's rows. */
    data class Success(val counts: BackupCounts) : ImportResult

    sealed interface Failure : ImportResult

    /** The file's `schemaVersion` is not one this build reads (1 and 2 are). */
    data class UnsupportedVersion(val schemaVersion: Long) : Failure

    /**
     * The file is not UTF-8 JSON of the backup format: bad syntax, a missing key, a wrong value
     * type or an unknown enum name. [detail] is for logs, not for display.
     */
    data class Malformed(val detail: String) : Failure

    /** The file is larger than [limitBytes]; it was not read to the end. */
    data class TooLarge(val limitBytes: Long) : Failure

    /** The file is well-formed but its data breaks a rule of the database. */
    data class Invalid(val problem: BackupProblem) : Failure

    /** The file could not be opened or read. [detail] is for logs, not for display. */
    data class ReadFailed(val detail: String) : Failure

    /** The database refused the write; the transaction was rolled back. [detail] is for logs. */
    data class WriteFailed(val detail: String) : Failure
}

/** The tables of a backup file, for naming where a [BackupProblem] is. */
enum class BackupTable {
    ACCOUNTS,
    CATEGORIES,
    TRANSACTIONS,
    MONTHLY_BUDGETS,
    RECURRING_RULES,
}

/** The first data rule a backup file breaks. Ids are the file's own row ids. */
sealed interface BackupProblem {

    /** A row id is 0 or negative; stored rows always have positive ids. */
    data class NonPositiveId(val table: BackupTable, val id: Long) : BackupProblem

    /** Two rows of one table share an id. */
    data class DuplicateId(val table: BackupTable, val id: Long) : BackupProblem

    /** An account or category has a blank name. */
    data class BlankName(val table: BackupTable, val id: Long) : BackupProblem

    /** An account or budget uses a currency code the app does not support. */
    data class UnsupportedCurrency(
        val table: BackupTable,
        val id: Long,
        val currencyCode: String,
    ) : BackupProblem

    /**
     * A transaction breaks a rule of the transaction validator, including a reference to an
     * account or category missing from the file. Archived references are allowed.
     */
    data class InvalidTransaction(val id: Long, val reason: ValidationReason) : BackupProblem

    /** A transaction's `date_epoch_day` is outside the range of a date. */
    data class DateOutOfRange(val id: Long, val dateEpochDay: Long) : BackupProblem

    /** A repeating entry breaks a rule of the transaction validator, as [InvalidTransaction]. */
    data class InvalidRecurringRule(val id: Long, val reason: ValidationReason) : BackupProblem

    /** A repeating entry's next date is not one of its due dates. */
    data class InvalidRecurringDate(val id: Long) : BackupProblem

    /** A budget's `limit_minor` is not strictly greater than 0. */
    data class BudgetLimitNotPositive(val id: Long) : BackupProblem

    /** A budget's `year_month` is not a valid `YYYY-MM` month. */
    data class InvalidYearMonth(val id: Long, val yearMonth: String) : BackupProblem

    /** A budget's category is missing from the file or is not an expense category. */
    data class InvalidBudgetCategory(val id: Long, val categoryId: Long) : BackupProblem

    /** Two budgets share the unique key (category, month, currency). */
    data class DuplicateBudgetKey(
        val id: Long,
        val categoryId: Long,
        val yearMonth: String,
        val currencyCode: String,
    ) : BackupProblem
}
