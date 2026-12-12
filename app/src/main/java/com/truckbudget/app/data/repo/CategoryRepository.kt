package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Income and expense categories. They are archived, never deleted. */
@Singleton
class CategoryRepository @Inject constructor(
    database: AppDatabase,
) {
    private val categoryDao = database.categoryDao()

    /** Categories of [type] that are not archived, in id order. */
    fun observeActiveByType(type: CategoryType): Flow<List<Category>> =
        categoryDao.observeActiveByType(type).map { categories -> categories.map { it.toDomain() } }

    /** Every category, archived ones included, in id order. */
    fun observeAll(): Flow<List<Category>> =
        categoryDao.observeAll().map { categories -> categories.map { it.toDomain() } }

    suspend fun getById(id: Long): Category? = categoryDao.getById(id)?.toDomain()

    /**
     * @return The id of the new category.
     * @throws IllegalArgumentException If the name is blank.
     */
    suspend fun insert(category: Category): Long {
        validate(category)
        return categoryDao.insert(category.toEntity())
    }

    /**
     * Overwrites the stored category with the same id, including its archived flag.
     *
     * @throws IllegalArgumentException If the name is blank.
     * @throws IllegalStateException If no category has this id.
     */
    suspend fun update(category: Category) {
        validate(category)
        check(categoryDao.update(category.toEntity()) == 1) {
            "Category ${category.id} does not exist"
        }
    }

    /**
     * Archives the category; it and its history stay in the database.
     *
     * @throws IllegalStateException If no category has this id.
     */
    suspend fun archive(id: Long) {
        check(categoryDao.setArchived(id, archived = true) == 1) { "Category $id does not exist" }
    }

    private fun validate(category: Category) {
        require(category.name.isNotBlank()) { "Category name must not be blank" }
    }
}
