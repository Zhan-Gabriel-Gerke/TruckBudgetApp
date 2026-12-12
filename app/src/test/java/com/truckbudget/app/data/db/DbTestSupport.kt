package com.truckbudget.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Shared helpers for the Room tests. Every database is in memory and seeded like production. */
object DbTestSupport {

    /** 2026-12-12T10:00:00Z, the fixed "now" of every repository test. */
    val NOW: Instant = Instant.parse("2026-12-12T10:00:00Z")

    fun inMemoryDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        AppDatabase::class.java,
    )
        .addCallback(DatabaseSeeder())
        .allowMainThreadQueries()
        .build()

    fun fixedClock(instant: Instant = NOW): Clock = Clock.fixed(instant, ZoneOffset.UTC)

    fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        LocalDate.of(year, month, dayOfMonth).toEpochDay()

    /** Runs a single-value SQL query such as `SELECT COUNT(*) ...` directly on the database. */
    fun AppDatabase.queryLong(sql: String): Long =
        openHelper.readableDatabase.query(sql).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    fun AppDatabase.countRows(table: String): Long = queryLong("SELECT COUNT(*) FROM $table")

    /**
     * Waits, in real time, for the first value of [this] that matches [predicate]. Room emits on
     * its own threads, so the virtual time of `runTest` must not drive the timeout.
     */
    suspend fun <T> Flow<T>.awaitValue(
        timeoutMillis: Long = 5_000,
        predicate: (T) -> Boolean = { true },
    ): T = withContext(Dispatchers.Default) { withTimeout(timeoutMillis) { first(predicate) } }
}

/** A clock whose instant the test moves forward, for deterministic `created_at_utc` values. */
class MutableClock(var instant: Instant = DbTestSupport.NOW) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = instant

    fun advanceMillis(millis: Long) {
        instant = instant.plusMillis(millis)
    }
}
