package com.truckbudget.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.domain.model.CategoryType
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseSeederTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun newDatabase_hasExactlyTheTwentyDefaultCategoriesWithFixedIds() = runTest {
        val db = DbTestSupport.inMemoryDatabase()
        try {
            val categories = CategoryRepository(db).observeAll().first()

            assertEquals((1L..20L).toList(), categories.map { it.id })
            assertTrue(categories.filter { it.id in 1L..14L }.all { it.type == CategoryType.EXPENSE })
            assertTrue(categories.filter { it.id in 15L..20L }.all { it.type == CategoryType.INCOME })
            assertTrue(categories.none { it.isArchived })
            assertTrue(categories.all { it.name.isNotBlank() && it.iconKey.startsWith("ic_") })
            assertEquals(20, categories.map { it.iconKey }.toSet().size)
            assertEquals(
                DefaultCategories.all.map { listOf(it.id, it.name, it.type, it.iconKey, it.colorHex) },
                categories.map { listOf(it.id, it.name, it.type, it.iconKey, it.colorHex) },
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun activeCategoriesByType_splitFourteenExpenseAndSixIncome() = runTest {
        val db = DbTestSupport.inMemoryDatabase()
        try {
            val repo = CategoryRepository(db)

            assertEquals((1L..14L).toList(), repo.observeActiveByType(CategoryType.EXPENSE).first().map { it.id })
            assertEquals((15L..20L).toList(), repo.observeActiveByType(CategoryType.INCOME).first().map { it.id })
        } finally {
            db.close()
        }
    }

    @Test
    fun runningTheSeederAgainOnTheSameDatabase_doesNotDuplicate() {
        val db = DbTestSupport.inMemoryDatabase()
        try {
            val sqlite = db.openHelper.writableDatabase
            assertEquals(20L, db.countRows("categories"))

            DatabaseSeeder().onCreate(sqlite)

            assertEquals(20L, db.countRows("categories"))
        } finally {
            db.close()
        }
    }

    @Test
    fun reopeningAFileDatabase_keepsTwentyCategoriesAndUserAdditions() = runTest {
        val file = File(temporaryFolder.root, "seed-test.db")
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addCallback(DatabaseSeeder())
            .allowMainThreadQueries()
            .build()

        val first = open()
        assertEquals(20, first.categoryDao().count())
        first.categoryDao().setArchived(3, archived = true)
        first.close()

        val second = open()
        try {
            assertEquals(20, second.categoryDao().count())
            assertTrue(second.categoryDao().getById(3)!!.isArchived)
            assertFalse(second.categoryDao().getById(4)!!.isArchived)
        } finally {
            second.close()
        }
    }
}
