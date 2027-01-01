package com.truckbudget.app.data.backup

import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.data.repo.toDomain
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.RecurrenceSchedule
import com.truckbudget.app.domain.service.TransactionValidator
import com.truckbudget.app.domain.service.ValidationReason
import com.truckbudget.app.domain.service.ValidationResult
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

/** The rows of a checked backup, ready to be written with their own ids. */
internal data class BackupSnapshot(
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val monthlyBudgets: List<MonthlyBudgetEntity>,
    val recurringRules: List<RecurringRuleEntity>,
) {
    val counts: BackupCounts
        get() = BackupCounts(
            accounts = accounts.size,
            categories = categories.size,
            transactions = transactions.size,
            monthlyBudgets = monthlyBudgets.size,
            recurringRules = recurringRules.size,
        )
}

/**
 * Checks a decoded backup file against the rules the repositories enforce, using only the
 * file's own rows: an import replaces the whole database, so every reference must resolve
 * inside the file.
 *
 * The one deliberate difference from normal writes: archived accounts and categories may be
 * referenced, because a backup holds history. Transactions pass through [TransactionValidator]
 * with `existing` set to the transaction itself, the same way a restore of a deleted row does,
 * which accepts archived references and nothing else. Repeating entries pass the same way. Budgets may likewise use an archived
 * expense category.
 */
internal object BackupValidator {

    sealed interface Outcome {
        data class Valid(val snapshot: BackupSnapshot) : Outcome

        data class Rejected(val failure: ImportResult.Failure) : Outcome
    }

    fun validate(file: BackupFileDto): Outcome = try {
        Outcome.Valid(check(file))
    } catch (rejection: Rejection) {
        Outcome.Rejected(rejection.failure)
    }

    /** Ends validation early with [failure]; never leaves this object. */
    private class Rejection(val failure: ImportResult.Failure) : Exception(null, null, false, false)

    private fun reject(problem: BackupProblem): Nothing =
        throw Rejection(ImportResult.Invalid(problem))

    private fun malformed(detail: String): Nothing = throw Rejection(ImportResult.Malformed(detail))

    private fun check(file: BackupFileDto): BackupSnapshot {
        checkIds(BackupTable.ACCOUNTS, file.accounts.map { it.id })
        checkIds(BackupTable.CATEGORIES, file.categories.map { it.id })
        checkIds(BackupTable.TRANSACTIONS, file.transactions.map { it.id })
        checkIds(BackupTable.MONTHLY_BUDGETS, file.monthlyBudgets.map { it.id })
        checkIds(BackupTable.RECURRING_RULES, file.recurringRules.map { it.id })

        val accounts = file.accounts.map(::toAccount)
        val categories = file.categories.map(::toCategory)
        val accountsById = accounts.associateBy { it.id }
        val categoriesById = categories.associateBy { it.id }
        val transactions = file.transactions.map { toTransaction(it, accountsById, categoriesById) }
        val budgets = toBudgets(file.monthlyBudgets, categoriesById)
        val rules = file.recurringRules.map { toRecurringRule(it, accountsById, categoriesById) }
        return BackupSnapshot(accounts, categories, transactions, budgets, rules)
    }

    private fun checkIds(table: BackupTable, ids: List<Long>) {
        val seen = HashSet<Long>(ids.size * 2)
        ids.forEach { id ->
            if (id <= 0) reject(BackupProblem.NonPositiveId(table, id))
            if (!seen.add(id)) reject(BackupProblem.DuplicateId(table, id))
        }
    }

    private fun toAccount(dto: AccountDto): AccountEntity {
        if (dto.name.isBlank()) reject(BackupProblem.BlankName(BackupTable.ACCOUNTS, dto.id))
        if (!CurrencyScale.isValid(dto.currencyCode)) {
            reject(BackupProblem.UnsupportedCurrency(BackupTable.ACCOUNTS, dto.id, dto.currencyCode))
        }
        return AccountEntity(
            id = dto.id,
            name = dto.name,
            type = enumByName<AccountType>(dto.type, "account ${dto.id} type"),
            currencyCode = dto.currencyCode,
            initialBalanceMinor = dto.initialBalanceMinor,
            isArchived = dto.isArchived,
            createdAtUtc = dto.createdAtUtc,
        )
    }

    private fun toCategory(dto: CategoryDto): CategoryEntity {
        if (dto.name.isBlank()) reject(BackupProblem.BlankName(BackupTable.CATEGORIES, dto.id))
        return CategoryEntity(
            id = dto.id,
            name = dto.name,
            type = enumByName<CategoryType>(dto.type, "category ${dto.id} type"),
            iconKey = dto.iconKey,
            colorHex = dto.colorHex,
            isArchived = dto.isArchived,
        )
    }

    private fun toTransaction(
        dto: TransactionDto,
        accountsById: Map<Long, AccountEntity>,
        categoriesById: Map<Long, CategoryEntity>,
        invalid: (ValidationReason) -> BackupProblem = { BackupProblem.InvalidTransaction(dto.id, it) },
    ): TransactionEntity {
        val type = enumByName<TransactionType>(dto.type, "transaction ${dto.id} type")
        if (dto.dateEpochDay !in MIN_EPOCH_DAY..MAX_EPOCH_DAY) {
            reject(BackupProblem.DateOutOfRange(dto.id, dto.dateEpochDay))
        }
        val entity = TransactionEntity(
            id = dto.id,
            type = type,
            amountMinor = dto.amountMinor,
            accountId = dto.accountId,
            targetAccountId = dto.targetAccountId,
            targetAmountMinor = dto.targetAmountMinor,
            categoryId = dto.categoryId,
            dateEpochDay = dto.dateEpochDay,
            note = dto.note,
            createdAtUtc = dto.createdAtUtc,
        )
        val draft = entity.toDomain()
        val account = accountsById[dto.accountId]
        val targetAccount = dto.targetAccountId?.let(accountsById::get)
        val result = TransactionValidator.validate(
            draft = draft,
            account = account?.toDomain(),
            category = dto.categoryId?.let(categoriesById::get)?.toDomain(),
            targetAccount = targetAccount?.toDomain(),
            // As for a restored row: archived references the row already has are accepted.
            existing = draft,
        )
        if (result is ValidationResult.Invalid) {
            reject(invalid(result.reason))
        }
        // Stored the way TransactionRepository stores every transfer.
        val isRedundantTargetAmount = type == TransactionType.TRANSFER &&
            account?.currencyCode == targetAccount?.currencyCode &&
            dto.targetAmountMinor == dto.amountMinor
        return if (isRedundantTargetAmount) entity.copy(targetAmountMinor = null) else entity
    }

    /** A rule is checked as the entry it would write next. */
    private fun toRecurringRule(
        dto: RecurringRuleDto,
        accountsById: Map<Long, AccountEntity>,
        categoriesById: Map<Long, CategoryEntity>,
    ): RecurringRuleEntity {
        val frequency = enumByName<RepeatFrequency>(dto.frequency, "recurring rule ${dto.id} frequency")
        val inRange = MIN_EPOCH_DAY..MAX_EPOCH_DAY
        if (dto.anchorEpochDay !in inRange || dto.nextEpochDay !in inRange ||
            !RecurrenceSchedule.isDueDate(frequency, dto.anchorEpochDay, dto.nextEpochDay)
        ) {
            reject(BackupProblem.InvalidRecurringDate(dto.id))
        }
        val entry = toTransaction(
            dto = TransactionDto(
                id = dto.id,
                type = dto.type,
                amountMinor = dto.amountMinor,
                accountId = dto.accountId,
                targetAccountId = dto.targetAccountId,
                targetAmountMinor = dto.targetAmountMinor,
                categoryId = dto.categoryId,
                dateEpochDay = dto.nextEpochDay,
                note = dto.note,
                createdAtUtc = dto.createdAtUtc,
            ),
            accountsById = accountsById,
            categoriesById = categoriesById,
            invalid = { BackupProblem.InvalidRecurringRule(dto.id, it) },
        )
        return RecurringRuleEntity(
            id = entry.id,
            type = entry.type,
            amountMinor = entry.amountMinor,
            accountId = entry.accountId,
            targetAccountId = entry.targetAccountId,
            targetAmountMinor = entry.targetAmountMinor,
            categoryId = entry.categoryId,
            note = entry.note,
            frequency = frequency,
            anchorEpochDay = dto.anchorEpochDay,
            nextEpochDay = entry.dateEpochDay,
            createdAtUtc = entry.createdAtUtc,
        )
    }

    private fun toBudgets(
        dtos: List<MonthlyBudgetDto>,
        categoriesById: Map<Long, CategoryEntity>,
    ): List<MonthlyBudgetEntity> {
        val keys = HashSet<Triple<Long, String, String>>(dtos.size * 2)
        return dtos.map { dto ->
            if (dto.limitMinor <= 0) reject(BackupProblem.BudgetLimitNotPositive(dto.id))
            if (!isYearMonth(dto.yearMonth)) {
                reject(BackupProblem.InvalidYearMonth(dto.id, dto.yearMonth))
            }
            if (!CurrencyScale.isValid(dto.currencyCode)) {
                reject(
                    BackupProblem.UnsupportedCurrency(
                        BackupTable.MONTHLY_BUDGETS,
                        dto.id,
                        dto.currencyCode,
                    ),
                )
            }
            if (categoriesById[dto.categoryId]?.type != CategoryType.EXPENSE) {
                reject(BackupProblem.InvalidBudgetCategory(dto.id, dto.categoryId))
            }
            if (!keys.add(Triple(dto.categoryId, dto.yearMonth, dto.currencyCode))) {
                reject(
                    BackupProblem.DuplicateBudgetKey(
                        dto.id,
                        dto.categoryId,
                        dto.yearMonth,
                        dto.currencyCode,
                    ),
                )
            }
            MonthlyBudgetEntity(
                id = dto.id,
                categoryId = dto.categoryId,
                yearMonth = dto.yearMonth,
                currencyCode = dto.currencyCode,
                limitMinor = dto.limitMinor,
            )
        }
    }

    /** The same rule as BudgetRepository: exactly `YYYY-MM` and a real month. */
    private fun isYearMonth(value: String): Boolean {
        if (!YEAR_MONTH.matches(value)) return false
        return try {
            YearMonth.parse(value)
            true
        } catch (_: DateTimeParseException) {
            false
        }
    }

    private inline fun <reified E : Enum<E>> enumByName(name: String, what: String): E =
        enumValues<E>().firstOrNull { it.name == name } ?: malformed("Unknown $what: $name")

    private val YEAR_MONTH = Regex("""^[0-9]{4}-[0-9]{2}$""")
    private val MIN_EPOCH_DAY = LocalDate.MIN.toEpochDay()
    private val MAX_EPOCH_DAY = LocalDate.MAX.toEpochDay()
}
