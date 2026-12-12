package com.truckbudget.app.data.db

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.SupportSQLiteConnection
import androidx.sqlite.execSQL

/**
 * Inserts [DefaultCategories] when a database is first created and its `categories` table is
 * empty, all inside one transaction. Attach it with `addCallback(DatabaseSeeder())` to any
 * database builder, production or in-memory.
 *
 * Room calls `onCreate(SQLiteConnection)`. With the default Android open helper (no driver set)
 * the connection wraps a [SupportSQLiteDatabase] and seeding runs in the
 * `onCreate(SupportSQLiteDatabase)` overload; with an `SQLiteDriver` it runs on the connection.
 */
class DatabaseSeeder : RoomDatabase.Callback() {

    override fun onCreate(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            val isEmpty = db.query(COUNT_SQL).use { cursor ->
                cursor.moveToFirst() && cursor.getLong(0) == 0L
            }
            if (isEmpty) {
                DefaultCategories.all.forEach { category ->
                    db.execSQL(
                        INSERT_SQL,
                        arrayOf<Any>(
                            category.id,
                            category.name,
                            category.type.name,
                            category.iconKey,
                            category.colorHex,
                            if (category.isArchived) 1L else 0L,
                        ),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Room already holds a transaction here, so a savepoint makes the seeding atomic. */
    override fun onCreate(connection: SQLiteConnection) {
        if (connection is SupportSQLiteConnection) {
            // The default implementation hands the wrapped database to the overload above.
            super.onCreate(connection)
            return
        }
        connection.execSQL("SAVEPOINT $SAVEPOINT")
        try {
            val isEmpty = connection.prepare(COUNT_SQL).use { statement ->
                statement.step() && statement.getLong(0) == 0L
            }
            if (isEmpty) {
                DefaultCategories.all.forEach { category ->
                    connection.prepare(INSERT_SQL).use { statement ->
                        statement.bindLong(1, category.id)
                        statement.bindText(2, category.name)
                        statement.bindText(3, category.type.name)
                        statement.bindText(4, category.iconKey)
                        statement.bindLong(5, category.colorHex)
                        statement.bindLong(6, if (category.isArchived) 1L else 0L)
                        statement.step()
                    }
                }
            }
            connection.execSQL("RELEASE SAVEPOINT $SAVEPOINT")
        } catch (error: Throwable) {
            // A failure while undoing must not hide the original error.
            runCatching { connection.execSQL("ROLLBACK TO SAVEPOINT $SAVEPOINT") }
                .exceptionOrNull()?.let(error::addSuppressed)
            runCatching { connection.execSQL("RELEASE SAVEPOINT $SAVEPOINT") }
                .exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }

    private companion object {
        const val SAVEPOINT = "seed_default_categories"
        const val COUNT_SQL = "SELECT COUNT(*) FROM categories"
        const val INSERT_SQL =
            "INSERT INTO categories (id, name, type, icon_key, color_hex, is_archived) " +
                "VALUES (?, ?, ?, ?, ?, ?)"
    }
}
