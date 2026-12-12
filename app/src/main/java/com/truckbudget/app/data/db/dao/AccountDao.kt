package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.AccountWithBalance
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {

    /**
     * Active accounts with their live balance (specification section 5.1): the initial balance,
     * plus income, minus expenses and outgoing transfers, plus incoming transfers credited with
     * `target_amount_minor` when present, otherwise `amount_minor`.
     */
    @Query(
        """
        SELECT
          a.*,
          a.initial_balance_minor
            + COALESCE((
              SELECT SUM(
                CASE
                  WHEN t.type = 'INCOME' THEN t.amount_minor
                  WHEN t.type IN ('EXPENSE', 'TRANSFER') THEN -t.amount_minor
                  ELSE 0
                END
              )
              FROM transactions t
              WHERE t.account_id = a.id
            ), 0)
            + COALESCE((
              SELECT SUM(COALESCE(t.target_amount_minor, t.amount_minor))
              FROM transactions t
              WHERE t.type = 'TRANSFER' AND t.target_account_id = a.id
            ), 0) AS current_balance_minor
        FROM accounts a
        WHERE a.is_archived = 0
        ORDER BY a.created_at_utc ASC, a.id ASC
        """,
    )
    fun observeActiveWithBalance(): Flow<List<AccountWithBalance>>

    /** Every account, archived ones included, oldest first. */
    @Query("SELECT * FROM accounts ORDER BY created_at_utc ASC, id ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getById(id: Long): AccountEntity?

    /** @return The new row id. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(account: AccountEntity): Long

    /** @return The number of rows updated: 1, or 0 if no account has this id. */
    @Update
    suspend fun update(account: AccountEntity): Int

    /** @return The number of rows updated: 1, or 0 if no account has this id. */
    @Query("UPDATE accounts SET is_archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int
}
