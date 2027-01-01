package com.truckbudget.app.data.backup

import android.content.ContentResolver
import android.database.SQLException
import android.net.Uri
import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.di.IoDispatcher
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Manual backup and restore as a versioned JSON file (specification section 6.6). The database
 * file is never copied; rows are read and written through Room.
 *
 * The stream functions are the core API. The [Uri] overloads open documents picked with the
 * Storage Access Framework (`CreateDocument("application/json")` / `OpenDocument`).
 */
@Singleton
class BackupService @Inject constructor(
    private val database: AppDatabase,
    private val clock: Clock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val backupDao = database.backupDao()

    /**
     * Writes every row of every table, archived ones included, to [out] as backup JSON. All
     * tables are read in one database transaction, so the file is a consistent snapshot. [out]
     * is flushed but not closed; the caller owns it.
     *
     * @return The number of rows written per table.
     * @throws IOException If writing to [out] fails.
     */
    suspend fun export(out: OutputStream): BackupCounts = withContext(ioDispatcher) {
        val snapshot = database.withTransaction {
            BackupSnapshot(
                accounts = backupDao.allAccounts(),
                categories = backupDao.allCategories(),
                transactions = backupDao.allTransactions(),
                monthlyBudgets = backupDao.allMonthlyBudgets(),
                recurringRules = backupDao.allRecurringRules(),
            )
        }
        val file = BackupFileDto(
            schemaVersion = BackupFormat.SCHEMA_VERSION,
            exportedAtUtc = clock.millis(),
            accounts = snapshot.accounts.map { it.toDto() },
            categories = snapshot.categories.map { it.toDto() },
            transactions = snapshot.transactions.map { it.toDto() },
            monthlyBudgets = snapshot.monthlyBudgets.map { it.toDto() },
            recurringRules = snapshot.recurringRules.map { it.toDto() },
        )
        out.write(BackupFormat.json.encodeToString(BackupFileDto.serializer(), file).toByteArray())
        out.flush()
        snapshot.counts
    }

    /**
     * Replaces the whole database with the backup read from [input]. The file is read (at most
     * [BackupFormat.MAX_IMPORT_BYTES]), decoded and fully validated before anything is written;
     * then, in one transaction, every table is emptied and the file's rows are inserted with
     * their own ids. On any [ImportResult.Failure] the database is unchanged. [input] is not
     * closed; the caller owns it.
     */
    suspend fun import(input: InputStream): ImportResult = withContext(ioDispatcher) {
        val bytes = try {
            readBounded(input, BackupFormat.MAX_IMPORT_BYTES)
        } catch (error: IOException) {
            return@withContext ImportResult.ReadFailed(error.toString())
        } ?: return@withContext ImportResult.TooLarge(BackupFormat.MAX_IMPORT_BYTES)

        val file = when (val decoded = decode(bytes)) {
            is Decoded.File -> decoded.file
            is Decoded.Failed -> return@withContext decoded.failure
        }
        val snapshot = when (val outcome = BackupValidator.validate(file)) {
            is BackupValidator.Outcome.Valid -> outcome.snapshot
            is BackupValidator.Outcome.Rejected -> return@withContext outcome.failure
        }
        try {
            replaceAll(snapshot)
        } catch (error: SQLException) {
            // withTransaction has rolled back: the database is as it was.
            return@withContext ImportResult.WriteFailed(error.toString())
        } catch (error: androidx.sqlite.SQLiteException) {
            // The same, when Room runs on an androidx.sqlite driver.
            return@withContext ImportResult.WriteFailed(error.toString())
        }
        ImportResult.Success(snapshot.counts)
    }

    /**
     * [export] into the document at [uri], truncating it first.
     *
     * @throws IOException If the document cannot be opened or written.
     */
    suspend fun export(contentResolver: ContentResolver, uri: Uri): BackupCounts =
        withContext(ioDispatcher) {
            contentResolver.openDocumentForWriting(uri).use { export(it) }
        }

    /** [import] from the document at [uri]; failing to open it gives [ImportResult.ReadFailed]. */
    suspend fun import(contentResolver: ContentResolver, uri: Uri): ImportResult =
        withContext(ioDispatcher) {
            val input = try {
                contentResolver.openInputStream(uri)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } ?: return@withContext ImportResult.ReadFailed("Cannot open $uri for reading")
            input.use { import(it) }
        }

    /** A file name to suggest to `CreateDocument`, such as `truckbudget-backup-2026-12-12.json`. */
    fun suggestedFileName(): String = "truckbudget-backup-${LocalDate.now(clock)}.json"

    private suspend fun replaceAll(snapshot: BackupSnapshot) {
        database.withTransaction {
            // Children first: entries and rules restrict deleting accounts and categories.
            backupDao.deleteAllRecurringRules()
            backupDao.deleteAllTransactions()
            backupDao.deleteAllMonthlyBudgets()
            backupDao.deleteAllAccounts()
            backupDao.deleteAllCategories()
            // Parents first, so every foreign key resolves as rows arrive.
            backupDao.insertCategories(snapshot.categories)
            backupDao.insertAccounts(snapshot.accounts)
            backupDao.insertTransactions(snapshot.transactions)
            backupDao.insertMonthlyBudgets(snapshot.monthlyBudgets)
            backupDao.insertRecurringRules(snapshot.recurringRules)
        }
    }

    private sealed interface Decoded {
        data class File(val file: BackupFileDto) : Decoded

        data class Failed(val failure: ImportResult.Failure) : Decoded
    }

    /** UTF-8 → JSON tree → version check → typed file. The version is read first on purpose. */
    private fun decode(bytes: ByteArray): Decoded {
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (error: CharacterCodingException) {
            return Decoded.Failed(ImportResult.Malformed("Not UTF-8 text: $error"))
        }
        return try {
            val root = BackupFormat.json.parseToJsonElement(text) as? JsonObject
                ?: return Decoded.Failed(ImportResult.Malformed("The top level is not an object"))
            val version = (root[BackupFormat.SCHEMA_VERSION_KEY] as? JsonPrimitive)
                ?.takeIf { !it.isString }
                ?.longOrNull
                ?: return Decoded.Failed(
                    ImportResult.Malformed("Missing or non-integer ${BackupFormat.SCHEMA_VERSION_KEY}"),
                )
            if (version !in BackupFormat.OLDEST_SCHEMA_VERSION..BackupFormat.SCHEMA_VERSION) {
                return Decoded.Failed(ImportResult.UnsupportedVersion(version))
            }
            // A version 1 file has no repeating entries, whatever it may say under their key.
            val current = if (version == 1L) {
                JsonObject(root + (RECURRING_RULES_KEY to JsonArray(emptyList())))
            } else {
                root
            }
            Decoded.File(BackupFormat.json.decodeFromJsonElement(BackupFileDto.serializer(), current))
        } catch (error: SerializationException) {
            Decoded.Failed(ImportResult.Malformed(error.message ?: error.toString()))
        } catch (error: IllegalArgumentException) {
            // kotlinx.serialization reports some type mismatches as IllegalArgumentException.
            Decoded.Failed(ImportResult.Malformed(error.message ?: error.toString()))
        }
    }

    /**
     * Reads [input] to its end, or returns `null` as soon as more than [limit] bytes arrive, so
     * an oversized file is never held in memory whole.
     */
    private fun readBounded(input: InputStream, limit: Long): ByteArray? {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(CHUNK_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            total += read
            if (total > limit) return null
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private companion object {
        const val CHUNK_BYTES = 64 * 1024
    }
}

/**
 * Opens the document at [uri], picked with the Storage Access Framework, emptied for writing.
 *
 * @throws IOException If it cannot be opened.
 */
internal fun ContentResolver.openDocumentForWriting(uri: Uri): OutputStream = try {
    openOutputStream(uri, "wt")
} catch (error: SecurityException) {
    throw IOException("No write access to $uri", error)
} ?: throw FileNotFoundException("Cannot open $uri for writing")

private fun AccountEntity.toDto() = AccountDto(
    id = id,
    name = name,
    type = type.name,
    currencyCode = currencyCode,
    initialBalanceMinor = initialBalanceMinor,
    isArchived = isArchived,
    createdAtUtc = createdAtUtc,
)

private fun CategoryEntity.toDto() = CategoryDto(
    id = id,
    name = name,
    type = type.name,
    iconKey = iconKey,
    colorHex = colorHex,
    isArchived = isArchived,
)

private fun TransactionEntity.toDto() = TransactionDto(
    id = id,
    type = type.name,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    dateEpochDay = dateEpochDay,
    note = note,
    createdAtUtc = createdAtUtc,
)

private fun RecurringRuleEntity.toDto() = RecurringRuleDto(
    id = id,
    type = type.name,
    amountMinor = amountMinor,
    accountId = accountId,
    targetAccountId = targetAccountId,
    targetAmountMinor = targetAmountMinor,
    categoryId = categoryId,
    note = note,
    frequency = frequency.name,
    anchorEpochDay = anchorEpochDay,
    nextEpochDay = nextEpochDay,
    createdAtUtc = createdAtUtc,
)

private fun MonthlyBudgetEntity.toDto() = MonthlyBudgetDto(
    id = id,
    categoryId = categoryId,
    yearMonth = yearMonth,
    currencyCode = currencyCode,
    limitMinor = limitMinor,
)
