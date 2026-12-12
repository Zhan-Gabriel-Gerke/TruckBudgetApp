package com.truckbudget.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.domain.model.CategoryType
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.fail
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

    @Test
    fun driverPath_seedsInsideASavepoint() {
        val connection = FakeConnection(failOn = emptySet())

        DatabaseSeeder().onCreate(connection.proxy)

        assertEquals("SAVEPOINT seed_default_categories", connection.executed.first())
        assertEquals("RELEASE SAVEPOINT seed_default_categories", connection.executed.last())
        assertEquals(20, connection.executed.count { it.startsWith("INSERT INTO categories") })
    }

    @Test
    fun driverPath_rollsBackAndRethrowsTheOriginalError() {
        val connection = FakeConnection(failOn = setOf("INSERT"))

        val error = runSeederExpectingFailure(connection)

        assertEquals("INSERT failed", error.message)
        assertEquals(0, error.suppressed.size)
        assertTrue("ROLLBACK TO SAVEPOINT seed_default_categories" in connection.executed)
        assertEquals("RELEASE SAVEPOINT seed_default_categories", connection.executed.last())
    }

    @Test
    fun driverPath_failuresWhileUndoingAreSuppressedIntoTheOriginalError() {
        val connection = FakeConnection(failOn = setOf("SELECT", "ROLLBACK", "RELEASE"))

        val error = runSeederExpectingFailure(connection)

        assertEquals("SELECT failed", error.message)
        assertEquals(
            listOf("ROLLBACK failed", "RELEASE failed"),
            error.suppressed.map { it.message },
        )
    }

    private fun runSeederExpectingFailure(connection: FakeConnection): Throwable {
        try {
            DatabaseSeeder().onCreate(connection.proxy)
        } catch (error: IllegalStateException) {
            assertSame(connection.firstFailure, error)
            return error
        }
        fail("Expected the seeder to rethrow")
        error("unreachable")
    }

    /**
     * A driver connection that records every statement it steps. A statement whose SQL starts
     * with one of [failOn] throws `IllegalStateException("<prefix> failed")` when stepped.
     * `SELECT COUNT(*)` reports an empty table.
     */
    private class FakeConnection(private val failOn: Set<String>) {
        val executed = mutableListOf<String>()
        var firstFailure: Throwable? = null

        val proxy: SQLiteConnection = proxyOf(SQLiteConnection::class.java) { name, args ->
            when (name) {
                "prepare" -> statement(args!![0] as String)
                else -> null
            }
        }

        private fun statement(sql: String): SQLiteStatement =
            proxyOf(SQLiteStatement::class.java) { name, _ ->
                when (name) {
                    "step" -> {
                        executed += sql
                        failOn.firstOrNull { sql.startsWith(it) }?.let { prefix ->
                            val failure = IllegalStateException("$prefix failed")
                            if (firstFailure == null) firstFailure = failure
                            throw failure
                        }
                        sql.startsWith("SELECT")
                    }
                    "getLong" -> 0L
                    else -> null
                }
            }

        @Suppress("UNCHECKED_CAST")
        private fun <T> proxyOf(type: Class<T>, handler: (String, Array<Any?>?) -> Any?): T =
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
                val result = handler(method.name, args)
                when {
                    result != null -> result
                    method.returnType == Boolean::class.javaPrimitiveType -> false
                    method.returnType == Int::class.javaPrimitiveType -> 0
                    method.returnType == Long::class.javaPrimitiveType -> 0L
                    else -> null
                }
            } as T
    }
}
