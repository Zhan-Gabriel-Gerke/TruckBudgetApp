package com.truckbudget.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.db.DbTestSupport.queryLong
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Opens databases built from the committed schema of an older version with the app's own
 * migrations. Room compares the result with the current entities and refuses any difference.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun tearDown() {
        context.deleteDatabase(NAME)
    }

    private fun createFromSchema(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/${AppDatabase::class.java.name}/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        context.getDatabasePath(NAME).apply { parentFile!!.mkdirs() }.let { file ->
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                    val table = entity.getValue("tableName").jsonPrimitive.content
                    val indices = entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                    (listOf(entity) + indices).forEach {
                        db.execSQL(it.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    }
                }
                schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                db.version = schema.getValue("version").jsonPrimitive.int
                fill(db)
            }
        }
    }

    @Test
    fun from1To2_keepsEveryRow_andEntriesCanRepeat() = runTest {
        createFromSchema(1) { db ->
            db.execSQL("INSERT INTO accounts VALUES (1, 'Card', 'CARD', 'EUR', 10000, 0, 1)")
            db.execSQL("INSERT INTO categories VALUES (1, 'Groceries', 'EXPENSE', 'cart', 255, 0)")
            db.execSQL(
                "INSERT INTO transactions (id, type, amount_minor, account_id, category_id, date_epoch_day, note, " +
                    "created_at_utc) VALUES (7, 'EXPENSE', 1250, 1, 1, 20000, 'kept', 5)",
            )
            db.execSQL(
                "INSERT INTO monthly_budgets (id, category_id, year_month, currency_code, limit_minor) " +
                    "VALUES (3, 1, '2026-12', 'EUR', 40000)",
            )
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, NAME)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(2L, db.queryLong("PRAGMA user_version"))
            val transactions = TransactionRepository(db, DbTestSupport.fixedClock())
            assertEquals("kept", transactions.getById(7)!!.note)
            assertEquals(1L, db.countRows("monthly_budgets"))
            assertEquals(1L, db.countRows("accounts"))

            val recurring = RecurringRepository(db, transactions)
            val entry = Transaction(
                type = TransactionType.EXPENSE,
                amountMinor = 9_99,
                accountId = 1,
                categoryId = 1,
                dateEpochDay = 20_000,
            )
            recurring.insertRepeating(entry, RepeatFrequency.WEEKLY)
            assertEquals(20_007L, recurring.observeAll().first().single().rule.nextEpochDay)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val NAME = "migration-test.db"
    }
}
