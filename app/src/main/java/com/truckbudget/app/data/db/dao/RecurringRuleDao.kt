package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.RecurringRuleWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringRuleDao {

    /** Every rule with its account and category names, the soonest due first. */
    @Query(
        """
        SELECT
          r.*,
          a.name AS account_name,
          ta.name AS target_account_name,
          c.name AS category_name,
          c.icon_key AS category_icon_key
        FROM recurring_rules r
        INNER JOIN accounts a ON a.id = r.account_id
        LEFT JOIN accounts ta ON ta.id = r.target_account_id
        LEFT JOIN categories c ON c.id = r.category_id
        ORDER BY r.next_epoch_day ASC, r.id ASC
        """,
    )
    fun observeAll(): Flow<List<RecurringRuleWithDetails>>

    @Query("SELECT * FROM recurring_rules WHERE id = :id")
    suspend fun getById(id: Long): RecurringRuleEntity?

    @Insert
    suspend fun insert(rule: RecurringRuleEntity): Long

    @Query("UPDATE recurring_rules SET next_epoch_day = :nextEpochDay WHERE id = :id")
    suspend fun setNext(id: Long, nextEpochDay: Long)

    /** @return The number of rows deleted. */
    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    /** The number of rules that use [accountId] as `account_id` or `target_account_id`. */
    @Query(
        """
        SELECT COUNT(*) FROM recurring_rules
        WHERE account_id = :accountId OR target_account_id = :accountId
        """,
    )
    suspend fun countReferencingAccount(accountId: Long): Int
}
