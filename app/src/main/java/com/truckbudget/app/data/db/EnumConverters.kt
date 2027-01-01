package com.truckbudget.app.data.db

import androidx.room.TypeConverter
import com.truckbudget.app.domain.model.AccountType
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.TransactionType

/**
 * Stores each enum as its name, so the stored strings are exactly what the reference SQL in the
 * specification compares, such as `t.type = 'INCOME'`.
 */
class EnumConverters {

    @TypeConverter
    fun accountTypeToString(type: AccountType): String = type.name

    @TypeConverter
    fun stringToAccountType(stored: String): AccountType = AccountType.valueOf(stored)

    @TypeConverter
    fun categoryTypeToString(type: CategoryType): String = type.name

    @TypeConverter
    fun stringToCategoryType(stored: String): CategoryType = CategoryType.valueOf(stored)

    @TypeConverter
    fun transactionTypeToString(type: TransactionType): String = type.name

    @TypeConverter
    fun stringToTransactionType(stored: String): TransactionType = TransactionType.valueOf(stored)

    @TypeConverter
    fun repeatFrequencyToString(frequency: RepeatFrequency): String = frequency.name

    @TypeConverter
    fun stringToRepeatFrequency(stored: String): RepeatFrequency = RepeatFrequency.valueOf(stored)
}
