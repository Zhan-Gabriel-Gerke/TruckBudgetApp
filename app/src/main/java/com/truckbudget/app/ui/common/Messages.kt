package com.truckbudget.app.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.truckbudget.app.R
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.service.CurrencyScale
import com.truckbudget.app.domain.service.MoneyParseError
import com.truckbudget.app.domain.service.ValidationReason

/** The message for every repository validation reason. */
@get:StringRes
val ValidationReason.messageRes: Int
    get() = when (this) {
        ValidationReason.AMOUNT_NOT_POSITIVE -> R.string.validation_amount_not_positive
        ValidationReason.ACCOUNT_NOT_FOUND -> R.string.validation_account_not_found
        ValidationReason.ACCOUNT_ARCHIVED -> R.string.validation_account_archived
        ValidationReason.MISSING_CATEGORY -> R.string.validation_missing_category
        ValidationReason.CATEGORY_ARCHIVED -> R.string.validation_category_archived
        ValidationReason.CATEGORY_TYPE_MISMATCH -> R.string.validation_category_type_mismatch
        ValidationReason.UNEXPECTED_TARGET_ACCOUNT -> R.string.validation_unexpected_target_account
        ValidationReason.UNEXPECTED_TARGET_AMOUNT -> R.string.validation_unexpected_target_amount
        ValidationReason.UNEXPECTED_CATEGORY -> R.string.validation_unexpected_category
        ValidationReason.MISSING_TARGET_ACCOUNT -> R.string.validation_missing_target_account
        ValidationReason.SAME_ACCOUNT_TRANSFER -> R.string.validation_same_account_transfer
        ValidationReason.TARGET_ACCOUNT_ARCHIVED -> R.string.validation_target_account_archived
        ValidationReason.TARGET_AMOUNT_NOT_POSITIVE -> R.string.validation_target_amount_not_positive
        ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH ->
            R.string.validation_target_amount_currency_mismatch
        ValidationReason.MISSING_TARGET_AMOUNT -> R.string.validation_missing_target_amount
    }

@get:StringRes
val RepeatFrequency.labelRes: Int
    get() = when (this) {
        RepeatFrequency.WEEKLY -> R.string.repeat_weekly
        RepeatFrequency.MONTHLY -> R.string.repeat_monthly
    }

/** Why a due entry could not be written in, and what can be done: it has no fields to correct. */
val ValidationReason?.writeInFailedRes: Int
    get() = when (this) {
        ValidationReason.ACCOUNT_ARCHIVED,
        ValidationReason.TARGET_ACCOUNT_ARCHIVED,
        -> R.string.repeat_write_in_failed_account_archived
        ValidationReason.CATEGORY_ARCHIVED -> R.string.repeat_write_in_failed_category_archived
        else -> R.string.repeat_write_in_failed
    }

/** Why an undone deletion could not be written back, for the ledger's snackbar. */
val ValidationReason?.restoreFailedRes: Int
    get() = when (this) {
        ValidationReason.ACCOUNT_ARCHIVED,
        ValidationReason.TARGET_ACCOUNT_ARCHIVED,
        -> R.string.entry_restore_failed_account_archived
        ValidationReason.CATEGORY_ARCHIVED -> R.string.entry_restore_failed_category_archived
        else -> R.string.entry_restore_failed
    }

/** The inline message for an amount that did not parse in [currencyCode]. */
@Composable
fun moneyParseMessage(error: MoneyParseError, currencyCode: String?): String = when (error) {
    MoneyParseError.EMPTY -> stringResource(R.string.error_amount_empty)
    MoneyParseError.NOT_A_NUMBER -> stringResource(R.string.error_amount_not_a_number)
    MoneyParseError.TOO_MANY_DECIMALS ->
        if (currencyCode != null && CurrencyScale.isValid(currencyCode) &&
            CurrencyScale.scaleOf(currencyCode) == 0
        ) {
            stringResource(R.string.error_amount_whole, currencyCode)
        } else {
            stringResource(R.string.error_amount_decimals)
        }
    MoneyParseError.OUT_OF_RANGE -> stringResource(R.string.error_amount_out_of_range)
}

@get:StringRes
val AccountType.labelRes: Int
    get() = when (this) {
        AccountType.CASH -> R.string.account_type_cash
        AccountType.CARD -> R.string.account_type_card
        AccountType.SAVINGS -> R.string.account_type_savings
    }

/** The configuration's primary locale, read so that a locale change recomposes. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun currentLocale(): java.util.Locale =
    androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
