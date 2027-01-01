package com.truckbudget.app.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * The JSON backup file, version 2. These DTOs are the file format and are independent of the
 * Room entities: every name is fixed with @SerialName, so renaming a Kotlin property or a table
 * column never changes what is written or what old files mean. Top-level keys are camelCase;
 * row keys are the database column names. Money is a Long count of minor units, dates are
 * epoch days, timestamps are Unix milliseconds, and enums are written by name.
 *
 * No property has a default value, so a file missing any key is rejected as malformed. Unknown
 * keys are ignored, so a later build may add keys within the same schemaVersion.
 *
 * Version 1 is the same file without `recurringRules`, from before entries could repeat. It is
 * still read, as a file with none.
 */

/** The whole backup file. */
@Serializable
internal data class BackupFileDto(
    @SerialName("schemaVersion") val schemaVersion: Int,
    @SerialName("exportedAtUtc") val exportedAtUtc: Long,
    @SerialName("accounts") val accounts: List<AccountDto>,
    @SerialName("categories") val categories: List<CategoryDto>,
    @SerialName("transactions") val transactions: List<TransactionDto>,
    @SerialName("monthlyBudgets") val monthlyBudgets: List<MonthlyBudgetDto>,
    @SerialName(RECURRING_RULES_KEY) val recurringRules: List<RecurringRuleDto>,
)

@Serializable
internal data class AccountDto(
    @SerialName("id") val id: Long,
    @SerialName("name") val name: String,
    /** `CASH`, `CARD` or `SAVINGS`. */
    @SerialName("type") val type: String,
    @SerialName("currency_code") val currencyCode: String,
    @SerialName("initial_balance_minor") val initialBalanceMinor: Long,
    @SerialName("is_archived") val isArchived: Boolean,
    @SerialName("created_at_utc") val createdAtUtc: Long,
)

@Serializable
internal data class CategoryDto(
    @SerialName("id") val id: Long,
    @SerialName("name") val name: String,
    /** `INCOME` or `EXPENSE`. */
    @SerialName("type") val type: String,
    @SerialName("icon_key") val iconKey: String,
    @SerialName("color_hex") val colorHex: Long,
    @SerialName("is_archived") val isArchived: Boolean,
)

@Serializable
internal data class TransactionDto(
    @SerialName("id") val id: Long,
    /** `INCOME`, `EXPENSE` or `TRANSFER`. */
    @SerialName("type") val type: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("account_id") val accountId: Long,
    @SerialName("target_account_id") val targetAccountId: Long?,
    @SerialName("target_amount_minor") val targetAmountMinor: Long?,
    @SerialName("category_id") val categoryId: Long?,
    @SerialName("date_epoch_day") val dateEpochDay: Long,
    @SerialName("note") val note: String?,
    @SerialName("created_at_utc") val createdAtUtc: Long,
)

@Serializable
internal data class MonthlyBudgetDto(
    @SerialName("id") val id: Long,
    @SerialName("category_id") val categoryId: Long,
    @SerialName("year_month") val yearMonth: String,
    @SerialName("currency_code") val currencyCode: String,
    @SerialName("limit_minor") val limitMinor: Long,
)

@Serializable
internal data class RecurringRuleDto(
    @SerialName("id") val id: Long,
    /** `INCOME`, `EXPENSE` or `TRANSFER`. */
    @SerialName("type") val type: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("account_id") val accountId: Long,
    @SerialName("target_account_id") val targetAccountId: Long?,
    @SerialName("target_amount_minor") val targetAmountMinor: Long?,
    @SerialName("category_id") val categoryId: Long?,
    @SerialName("note") val note: String?,
    /** `WEEKLY` or `MONTHLY`. */
    @SerialName("frequency") val frequency: String,
    @SerialName("anchor_epoch_day") val anchorEpochDay: Long,
    @SerialName("next_epoch_day") val nextEpochDay: Long,
    @SerialName("created_at_utc") val createdAtUtc: Long,
)

/** The top-level key added in version 2. */
internal const val RECURRING_RULES_KEY: String = "recurringRules"

/** Constants and the JSON configuration of the backup format. */
internal object BackupFormat {

    /** The version this build writes, and the newest it reads. */
    const val SCHEMA_VERSION: Int = 2

    /** The oldest version this build reads. */
    const val OLDEST_SCHEMA_VERSION: Int = 1

    /** The top-level key read before the rest, so that a newer file is reported as such. */
    const val SCHEMA_VERSION_KEY: String = "schemaVersion"

    /** The largest file an import reads: 20 MiB. */
    const val MAX_IMPORT_BYTES: Long = 20L * 1024 * 1024

    /**
     * Strict JSON (no lenient syntax, no coercion of wrong types or unknown values), except that
     * unknown keys are ignored. Nulls are written explicitly so every column appears in the file.
     */
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        coerceInputValues = false
        explicitNulls = true
        encodeDefaults = true
        prettyPrint = false
    }
}
