package com.truckbudget.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.domain.model.CategoryType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {

    /** Categories of [type] that are not archived, in id order. */
    @Query("SELECT * FROM categories WHERE type = :type AND is_archived = 0 ORDER BY id ASC")
    fun observeActiveByType(type: CategoryType): Flow<List<CategoryEntity>>

    /** Every category, archived ones included, in id order. */
    @Query("SELECT * FROM categories ORDER BY id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    /** @return The new row id. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity): Long

    /** @return The number of rows updated: 1, or 0 if no category has this id. */
    @Update
    suspend fun update(category: CategoryEntity): Int

    /** @return The number of rows updated: 1, or 0 if no category has this id. */
    @Query("UPDATE categories SET is_archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean): Int

    /** The number of categories, archived ones included. */
    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int
}
