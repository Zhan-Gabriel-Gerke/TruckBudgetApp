package com.truckbudget.app.data.repo

import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CategoryRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: CategoryRepository

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        repo = CategoryRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insert_rejectsBlankNames() = runTest {
        listOf("", "  ", "\n").forEach { name ->
            try {
                repo.insert(category(name))
                fail("Expected IllegalArgumentException for '$name'")
            } catch (expected: IllegalArgumentException) {
                // Expected.
            }
        }
        assertEquals(20L, db.countRows("categories"))
    }

    @Test
    fun insert_addsACategoryAfterTheDefaults() = runTest {
        val id = repo.insert(category("Fuel"))

        assertEquals(21L, id)
        val stored = repo.getById(id)!!
        assertEquals("Fuel", stored.name)
        assertEquals(CategoryType.EXPENSE, stored.type)
        assertEquals("ic_fuel", stored.iconKey)
        assertEquals(0xFF123456, stored.colorHex)
        assertEquals(21L, repo.observeActiveByType(CategoryType.EXPENSE).first().last().id)
    }

    @Test
    fun update_validatesAndRequiresAnExistingRow() = runTest {
        val groceries = repo.getById(1)!!

        try {
            repo.update(groceries.copy(name = " "))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Expected.
        }
        try {
            repo.update(category("Ghost").copy(id = 999))
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
        assertEquals(groceries, repo.getById(1))

        repo.update(groceries.copy(name = "Food"))
        assertEquals("Food", repo.getById(1)!!.name)
    }

    @Test
    fun update_rejectsATypeChange() = runTest {
        val groceries = repo.getById(1)!!
        val salary = repo.getById(15)!!

        listOf(
            groceries.copy(type = CategoryType.INCOME),
            salary.copy(type = CategoryType.EXPENSE, name = "Renamed"),
        ).forEach { changed ->
            try {
                repo.update(changed)
                fail("Expected IllegalArgumentException for $changed")
            } catch (expected: IllegalArgumentException) {
                // Expected.
            }
        }
        assertEquals(groceries, repo.getById(1))
        assertEquals(salary, repo.getById(15))
    }

    @Test
    fun update_ofAMissingRowWithAnyType_throwsIllegalStateException() = runTest {
        try {
            repo.update(category("Ghost").copy(id = 999, type = CategoryType.INCOME))
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
        assertEquals(null, repo.getById(999))
    }

    @Test
    fun insert_rejectsANonZeroId() = runTest {
        listOf(1L, 999L).forEach { id ->
            try {
                repo.insert(category("Fuel").copy(id = id))
                fail("Expected IllegalArgumentException for id $id")
            } catch (expected: IllegalArgumentException) {
                // Expected.
            }
        }
        assertEquals(20L, db.countRows("categories"))
        assertEquals("Groceries", repo.getById(1)!!.name)
    }

    @Test
    fun archive_hidesFromActiveListsButKeepsTheRow() = runTest {
        repo.archive(2)

        val activeExpense = repo.observeActiveByType(CategoryType.EXPENSE).first().map { it.id }
        assertFalse(2L in activeExpense)
        assertEquals(13, activeExpense.size)
        assertTrue(repo.getById(2)!!.isArchived)
        assertEquals(20, repo.observeAll().first().size)
    }

    @Test
    fun archive_ofAMissingCategory_throwsIllegalStateException() = runTest {
        try {
            repo.archive(999)
            fail("Expected IllegalStateException")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
    }

    private fun category(name: String) = Category(
        name = name,
        type = CategoryType.EXPENSE,
        iconKey = "ic_fuel",
        colorHex = 0xFF123456,
    )
}
