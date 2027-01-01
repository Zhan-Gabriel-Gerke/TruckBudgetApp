package com.truckbudget.app.data.backup

import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.account
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.expense
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.income
import com.truckbudget.app.data.db.AccountBalanceQueryTest.Companion.transfer
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.day
import com.truckbudget.app.data.db.MutableClock
import com.truckbudget.app.data.db.entity.AccountEntity
import com.truckbudget.app.data.db.entity.CategoryEntity
import com.truckbudget.app.data.db.entity.MonthlyBudgetEntity
import com.truckbudget.app.data.db.entity.RecurringRuleEntity
import com.truckbudget.app.data.db.entity.TransactionEntity
import com.truckbudget.app.data.repo.AccountRepository
import com.truckbudget.app.data.repo.BudgetRepository
import com.truckbudget.app.data.repo.CategoryRepository
import com.truckbudget.app.data.repo.RecurringRepository
import com.truckbudget.app.data.repo.TransactionRepository
import com.truckbudget.app.domain.model.Category
import com.truckbudget.app.domain.model.CategoryType
import com.truckbudget.app.domain.model.MonthlyBudget
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.model.TransactionType
import com.truckbudget.app.domain.service.ValidationReason
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupServiceTest {

    private lateinit var db: AppDatabase
    private lateinit var clock: MutableClock
    private lateinit var service: BackupService
    private val otherDatabases = mutableListOf<AppDatabase>()

    private var eur = 0L
    private var usd = 0L
    private var jpy = 0L
    private var oldEur = 0L
    private var fuel = 0L
    private var crossCurrencyTransfer = 0L

    @Before
    fun setUp() = runTest {
        db = DbTestSupport.inMemoryDatabase()
        clock = MutableClock()
        service = BackupService(db, clock, Dispatchers.IO)
        populate(db)
    }

    @After
    fun tearDown() {
        db.close()
        otherDatabases.forEach { it.close() }
    }

    /**
     * Accounts in three currencies with different scales, an archived account and an archived
     * category that both have history, same- and cross-currency transfers, and budgets, one of
     * them on the archived category.
     */
    private suspend fun populate(target: AppDatabase) {
        val accounts = AccountRepository(target, clock)
        val categories = CategoryRepository(target)
        val transactions = TransactionRepository(target, clock)
        val budgets = BudgetRepository(target)

        eur = accounts.insert(account("Euro card", "EUR", initial = 10_000))
        clock.advanceMillis(1)
        usd = accounts.insert(account("Dollar cash", "USD", initial = -2_50))
        clock.advanceMillis(1)
        jpy = accounts.insert(account("Yen wallet", "JPY", initial = 5_000))
        clock.advanceMillis(1)
        oldEur = accounts.insert(account("Old savings", "EUR", initial = 1_00))
        fuel = categories.insert(
            Category(name = "Fuel", type = CategoryType.EXPENSE, iconKey = "ic_fuel", colorHex = 0xFF123456),
        )

        suspend fun add(draft: Transaction): Long {
            clock.advanceMillis(1_000)
            return transactions.insert(draft)
        }
        add(income(eur, 250_00))
        add(expense(eur, 12_34).copy(note = "Weekly shop ✓"))
        add(expense(usd, 7_00, category = fuel, date = day(2026, 11, 30)))
        add(transfer(eur, oldEur, 50_00))
        crossCurrencyTransfer = add(transfer(eur, usd, 100_00, targetAmount = 108_37))
        add(transfer(usd, jpy, 10_00, targetAmount = 1_520))
        add(expense(oldEur, 3_00, category = fuel))

        budgets.upsert(MonthlyBudget(categoryId = 1, yearMonth = "2026-12", currencyCode = "EUR", limitMinor = 400_00))
        budgets.upsert(MonthlyBudget(categoryId = fuel, yearMonth = "2026-11", currencyCode = "USD", limitMinor = 90_00))
        budgets.upsert(MonthlyBudget(categoryId = 2, yearMonth = "2026-12", currencyCode = "JPY", limitMinor = 20_000))

        // Two that repeat: one of them on the account and category archived below.
        val recurring = RecurringRepository(target, transactions)
        clock.advanceMillis(1_000)
        recurring.insertRepeating(expense(oldEur, 2_00, category = fuel, date = day(2026, 10, 31)), RepeatFrequency.MONTHLY)
        recurring.insertRepeating(transfer(eur, usd, 10_00, targetAmount = 10_80).copy(note = "Trip"), RepeatFrequency.WEEKLY)
        recurring.skipDue(1, day(2026, 11, 30))

        accounts.archive(oldEur)
        categories.archive(fuel)
    }

    // region roundtrip

    @Test
    fun roundtrip_intoAFreshDatabase_reproducesEveryTableAndEveryBalance() = runTest {
        val json = exportToBytes()
        val fresh = newDatabase()

        val result = BackupService(fresh, clock, Dispatchers.IO).import(ByteArrayInputStream(json))

        assertEquals(ImportResult.Success(BackupCounts(4, 21, 9, 3, 2)), result)
        assertEquals(dump(db), dump(fresh))
        assertEquals(balances(db), balances(fresh))
    }

    @Test
    fun roundtrip_keepsArchivedRowsAndCrossCurrencyTransfers() = runTest {
        val fresh = newDatabase()
        BackupService(fresh, clock, Dispatchers.IO).import(ByteArrayInputStream(exportToBytes()))

        val restored = dump(fresh)
        assertTrue(restored.accounts.single { it.id == oldEur }.isArchived)
        assertTrue(restored.categories.single { it.id == fuel }.isArchived)
        val transfer = restored.transactions.single { it.id == crossCurrencyTransfer }
        assertEquals(100_00L, transfer.amountMinor)
        assertEquals(108_37L, transfer.targetAmountMinor)
        assertEquals(usd, transfer.targetAccountId)
        assertEquals("Weekly shop ✓", restored.transactions.single { it.type == TransactionType.EXPENSE && it.note != null }.note)
        assertTrue(restored.monthlyBudgets.any { it.categoryId == fuel })
    }

    @Test
    fun roundtrip_isStable_exportOfTheImportEqualsTheOriginalExport() = runTest {
        val first = exportToBytes()
        val fresh = newDatabase()
        val freshService = BackupService(fresh, clock, Dispatchers.IO)
        freshService.import(ByteArrayInputStream(first))

        val second = ByteArrayOutputStream().also { freshService.export(it) }.toByteArray()

        assertEquals(first.decodeToString(), second.decodeToString())
    }

    @Test
    fun import_replacesAllPreexistingData() = runTest {
        val json = exportToBytes()
        val other = newDatabase()
        val otherAccounts = AccountRepository(other, clock)
        val stray = otherAccounts.insert(account("Stray", "GBP"))
        otherAccounts.insert(account("Stray 2", "GBP"))
        TransactionRepository(other, clock).insert(expense(stray, 1_00))
        CategoryRepository(other).insert(
            Category(name = "Stray category", type = CategoryType.INCOME, iconKey = "x", colorHex = 0),
        )

        val result = BackupService(other, clock, Dispatchers.IO).import(ByteArrayInputStream(json))

        assertTrue(result is ImportResult.Success)
        assertEquals(dump(db), dump(other))
        assertEquals(balances(db), balances(other))
    }

    @Test
    fun import_keepsIds_soLaterInsertsGetNewIds() = runTest {
        val fresh = newDatabase()
        BackupService(fresh, clock, Dispatchers.IO).import(ByteArrayInputStream(exportToBytes()))
        val before = dump(fresh)

        val newAccount = AccountRepository(fresh, clock).insert(account("New", "EUR"))
        val newCategory = CategoryRepository(fresh).insert(
            Category(name = "New", type = CategoryType.EXPENSE, iconKey = "ic_new", colorHex = 0),
        )
        val newTransaction = TransactionRepository(fresh, clock).insert(expense(newAccount, 1_00, category = newCategory))

        assertTrue(before.accounts.none { it.id == newAccount })
        assertTrue(before.categories.none { it.id == newCategory })
        assertTrue(before.transactions.none { it.id == newTransaction })
        assertTrue(newAccount > before.accounts.maxOf { it.id })
        assertTrue(newTransaction > before.transactions.maxOf { it.id })
    }

    @Test
    fun import_intoTheSameDatabase_isANoOpOnTheData() = runTest {
        val before = dump(db)

        val result = service.import(ByteArrayInputStream(exportToBytes()))

        assertTrue(result is ImportResult.Success)
        assertEquals(before, dump(db))
    }

    @Test
    fun import_storesARedundantSameCurrencyTargetAmountAsNull() = runTest {
        val json = mutate { file ->
            file.copy(
                transactions = file.transactions.map {
                    if (it.type == "TRANSFER" && it.targetAccountId == oldEur) {
                        it.copy(targetAmountMinor = it.amountMinor)
                    } else {
                        it
                    }
                },
            )
        }

        assertTrue(service.import(ByteArrayInputStream(json)) is ImportResult.Success)

        assertNull(dump(db).transactions.single { it.targetAccountId == oldEur }.targetAmountMinor)
    }

    @Test
    fun export_writesTheVersionedFormatWithEveryColumn() = runTest {
        val root = BackupFormat.json.parseToJsonElement(exportToBytes().decodeToString()).jsonObject

        assertEquals(JsonPrimitive(2), root["schemaVersion"])
        assertEquals(JsonPrimitive(DbTestSupport.NOW.toEpochMilli() + 8_003), root["exportedAtUtc"])
        assertEquals(
            setOf("id", "name", "type", "currency_code", "initial_balance_minor", "is_archived", "created_at_utc"),
            root["accounts"]!!.jsonArray.first().jsonObject.keys,
        )
        assertEquals(
            setOf("id", "name", "type", "icon_key", "color_hex", "is_archived"),
            root["categories"]!!.jsonArray.first().jsonObject.keys,
        )
        assertEquals(
            setOf(
                "id", "type", "amount_minor", "account_id", "target_account_id", "target_amount_minor",
                "category_id", "date_epoch_day", "note", "created_at_utc",
            ),
            root["transactions"]!!.jsonArray.first().jsonObject.keys,
        )
        assertEquals(
            setOf("id", "category_id", "year_month", "currency_code", "limit_minor"),
            root["monthlyBudgets"]!!.jsonArray.first().jsonObject.keys,
        )
        assertEquals(
            setOf(
                "id", "type", "amount_minor", "account_id", "target_account_id", "target_amount_minor",
                "category_id", "note", "frequency", "anchor_epoch_day", "next_epoch_day", "created_at_utc",
            ),
            root["recurringRules"]!!.jsonArray.first().jsonObject.keys,
        )
    }

    @Test
    fun import_readsAVersion1File_asOneWithoutRepeatingEntries() = runTest {
        val before = dump(db)
        val json = mutateTree { JsonObject(it - "recurringRules" + ("schemaVersion" to JsonPrimitive(1))) }

        val result = service.import(ByteArrayInputStream(json))

        assertEquals(ImportResult.Success(BackupCounts(4, 21, 9, 3, 0)), result)
        // Including those the database had: an import replaces everything.
        assertEquals(before.copy(recurringRules = emptyList()), dump(db))
    }

    @Test
    fun import_ignoresUnknownKeys() = runTest {
        val json = mutateTree { root ->
            val accounts = root["accounts"]!!.jsonArray.map { row ->
                JsonObject(row.jsonObject + ("nickname" to JsonPrimitive("future")))
            }
            JsonObject(
                root + ("accounts" to JsonArray(accounts)) +
                    ("futureTable" to JsonArray(emptyList())),
            )
        }

        assertTrue(service.import(ByteArrayInputStream(json)) is ImportResult.Success)
    }

    // endregion

    // region rejected files leave the database unchanged

    @Test
    fun rejects_aNewerSchemaVersion() = runTest {
        val json = mutateTree { JsonObject(it + ("schemaVersion" to JsonPrimitive(3))) }
        assertRejected(json, ImportResult.UnsupportedVersion(3))
    }

    @Test
    fun rejects_versionZero_evenWithANewShape() = runTest {
        assertRejected("""{"schemaVersion":0,"whatever":true}""".encodeToByteArray(), ImportResult.UnsupportedVersion(0))
        assertRejected("""{"schemaVersion":7}""".encodeToByteArray(), ImportResult.UnsupportedVersion(7))
    }

    @Test
    fun rejects_malformedJson() = runTest {
        assertMalformed("not json at all".encodeToByteArray())
        assertMalformed("".encodeToByteArray())
        assertMalformed("[1,2,3]".encodeToByteArray())
        assertMalformed("""{"accounts":[]}""".encodeToByteArray())
        assertMalformed("""{"schemaVersion":"1"}""".encodeToByteArray())
        assertMalformed(exportToBytes().copyOf(200))
        assertMalformed(byteArrayOf(0x7B, 0xC3.toByte(), 0x28, 0x7D))
    }

    @Test
    fun rejects_missingKeys() = runTest {
        assertMalformed(mutateTree { JsonObject(it - "monthlyBudgets") })
        // Required since version 2.
        assertMalformed(mutateTree { JsonObject(it - "recurringRules") })
        assertMalformed(
            mutateTree { root ->
                val rows = root["transactions"]!!.jsonArray.map { JsonObject(it.jsonObject - "note") }
                JsonObject(root + ("transactions" to JsonArray(rows)))
            },
        )
    }

    @Test
    fun rejects_wrongTypesAndUnknownEnumNames() = runTest {
        assertMalformed(
            mutateTree { root ->
                val rows = root["accounts"]!!.jsonArray.map {
                    JsonObject(it.jsonObject + ("initial_balance_minor" to JsonPrimitive("12.50")))
                }
                JsonObject(root + ("accounts" to JsonArray(rows)))
            },
        )
        assertMalformed(mutate { f -> f.copy(accounts = f.accounts.map { it.copy(type = "WALLET") }) })
        assertMalformed(mutate { f -> f.copy(categories = f.categories.map { it.copy(type = "expense") }) })
        assertMalformed(mutate { f -> f.copy(transactions = f.transactions.map { it.copy(type = "REFUND") }) })
    }

    @Test
    fun rejects_fileOverTheSizeLimit_withoutReadingItWhole() = runTest {
        val before = dump(db)
        val endless = object : InputStream() {
            var served = 0L
            override fun read(): Int = if (served++ < BackupFormat.MAX_IMPORT_BYTES + 1) ' '.code else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (served > BackupFormat.MAX_IMPORT_BYTES) return -1
                b.fill(' '.code.toByte(), off, off + len)
                served += len
                return len
            }
        }

        assertEquals(ImportResult.TooLarge(BackupFormat.MAX_IMPORT_BYTES), service.import(endless))
        assertEquals(before, dump(db))
    }

    @Test
    fun accepts_aFileExactlyAtTheSizeLimit() = runTest {
        val json = exportToBytes()
        val padded = json + ByteArray((BackupFormat.MAX_IMPORT_BYTES - json.size).toInt()) { ' '.code.toByte() }

        assertTrue(service.import(ByteArrayInputStream(padded)) is ImportResult.Success)
    }

    @Test
    fun rejects_duplicateAndNonPositiveIds() = runTest {
        assertInvalid(
            mutate { f -> f.copy(accounts = f.accounts + f.accounts.first().copy(name = "Twin")) },
            BackupProblem.DuplicateId(BackupTable.ACCOUNTS, eur),
        )
        assertInvalid(
            mutate { f -> f.copy(transactions = f.transactions + f.transactions.last()) },
            BackupProblem.DuplicateId(BackupTable.TRANSACTIONS, lastTransactionId()),
        )
        assertInvalid(
            mutate { f -> f.copy(categories = f.categories.map { if (it.id == 3L) it.copy(id = 0) else it }) },
            BackupProblem.NonPositiveId(BackupTable.CATEGORIES, 0),
        )
        assertInvalid(
            mutate { f -> f.copy(monthlyBudgets = f.monthlyBudgets.map { it.copy(id = -it.id) }) },
            BackupProblem.NonPositiveId(BackupTable.MONTHLY_BUDGETS, -1),
        )
    }

    @Test
    fun rejects_unsupportedCurrencies() = runTest {
        assertInvalid(
            mutate { f -> f.copy(accounts = f.accounts.map { if (it.id == usd) it.copy(currencyCode = "usd") else it }) },
            BackupProblem.UnsupportedCurrency(BackupTable.ACCOUNTS, usd, "usd"),
        )
        assertInvalid(
            mutate { f -> f.copy(monthlyBudgets = f.monthlyBudgets.map { it.copy(currencyCode = "XXX") }) },
            BackupProblem.UnsupportedCurrency(BackupTable.MONTHLY_BUDGETS, 1, "XXX"),
        )
    }

    @Test
    fun rejects_blankNames() = runTest {
        assertInvalid(
            mutate { f -> f.copy(categories = f.categories.map { if (it.id == 4L) it.copy(name = "  ") else it }) },
            BackupProblem.BlankName(BackupTable.CATEGORIES, 4),
        )
    }

    @Test
    fun rejects_transactionsThatBreakTheValidatorRules() = runTest {
        suspend fun withTransaction(id: Long, change: (TransactionDto) -> TransactionDto): ByteArray =
            mutate { f -> f.copy(transactions = f.transactions.map { if (it.id == id) change(it) else it }) }
        val incomeId = 1L
        val expenseId = 2L
        val sameCurrencyTransferId = 4L

        assertInvalidTransaction(withTransaction(expenseId) { it.copy(amountMinor = 0) }, expenseId, ValidationReason.AMOUNT_NOT_POSITIVE)
        assertInvalidTransaction(withTransaction(expenseId) { it.copy(accountId = 999) }, expenseId, ValidationReason.ACCOUNT_NOT_FOUND)
        assertInvalidTransaction(withTransaction(expenseId) { it.copy(categoryId = 999) }, expenseId, ValidationReason.MISSING_CATEGORY)
        assertInvalidTransaction(withTransaction(expenseId) { it.copy(categoryId = null) }, expenseId, ValidationReason.MISSING_CATEGORY)
        assertInvalidTransaction(withTransaction(incomeId) { it.copy(categoryId = 1) }, incomeId, ValidationReason.CATEGORY_TYPE_MISMATCH)
        assertInvalidTransaction(withTransaction(expenseId) { it.copy(targetAccountId = usd) }, expenseId, ValidationReason.UNEXPECTED_TARGET_ACCOUNT)
        assertInvalidTransaction(withTransaction(expenseId) { it.copy(targetAmountMinor = 5) }, expenseId, ValidationReason.UNEXPECTED_TARGET_AMOUNT)
        assertInvalidTransaction(withTransaction(sameCurrencyTransferId) { it.copy(categoryId = 1) }, sameCurrencyTransferId, ValidationReason.UNEXPECTED_CATEGORY)
        assertInvalidTransaction(withTransaction(sameCurrencyTransferId) { it.copy(targetAccountId = null) }, sameCurrencyTransferId, ValidationReason.MISSING_TARGET_ACCOUNT)
        assertInvalidTransaction(withTransaction(sameCurrencyTransferId) { it.copy(targetAccountId = 999) }, sameCurrencyTransferId, ValidationReason.MISSING_TARGET_ACCOUNT)
        assertInvalidTransaction(withTransaction(sameCurrencyTransferId) { it.copy(targetAccountId = eur) }, sameCurrencyTransferId, ValidationReason.SAME_ACCOUNT_TRANSFER)
        assertInvalidTransaction(withTransaction(sameCurrencyTransferId) { it.copy(targetAmountMinor = 49_99) }, sameCurrencyTransferId, ValidationReason.TARGET_AMOUNT_CURRENCY_MISMATCH)
        assertInvalidTransaction(withTransaction(crossCurrencyTransfer) { it.copy(targetAmountMinor = null) }, crossCurrencyTransfer, ValidationReason.MISSING_TARGET_AMOUNT)
        assertInvalidTransaction(withTransaction(crossCurrencyTransfer) { it.copy(targetAmountMinor = 0) }, crossCurrencyTransfer, ValidationReason.TARGET_AMOUNT_NOT_POSITIVE)
    }

    @Test
    fun rejects_aDateOutsideTheRangeOfLocalDate() = runTest {
        assertInvalid(
            mutate { f -> f.copy(transactions = f.transactions.map { if (it.id == 1L) it.copy(dateEpochDay = Long.MAX_VALUE) else it }) },
            BackupProblem.DateOutOfRange(1, Long.MAX_VALUE),
        )
    }

    @Test
    fun rejects_invalidRepeatingEntries() = runTest {
        suspend fun withRule(change: (RecurringRuleDto) -> RecurringRuleDto): ByteArray =
            mutate { f -> f.copy(recurringRules = f.recurringRules.map { if (it.id == 1L) change(it) else it }) }

        assertMalformed(withRule { it.copy(frequency = "DAILY") })
        assertInvalid(withRule { it.copy(nextEpochDay = it.nextEpochDay + 1) }, BackupProblem.InvalidRecurringDate(1))
        assertInvalid(withRule { it.copy(nextEpochDay = it.anchorEpochDay) }, BackupProblem.InvalidRecurringDate(1))
        assertInvalid(withRule { it.copy(anchorEpochDay = Long.MIN_VALUE) }, BackupProblem.InvalidRecurringDate(1))
        assertInvalid(
            withRule { it.copy(amountMinor = 0) },
            BackupProblem.InvalidRecurringRule(1, ValidationReason.AMOUNT_NOT_POSITIVE),
        )
        assertInvalid(
            withRule { it.copy(accountId = 999) },
            BackupProblem.InvalidRecurringRule(1, ValidationReason.ACCOUNT_NOT_FOUND),
        )
        assertInvalid(
            mutate { f -> f.copy(recurringRules = f.recurringRules + f.recurringRules.last()) },
            BackupProblem.DuplicateId(BackupTable.RECURRING_RULES, 2),
        )
    }

    @Test
    fun rejects_invalidBudgets() = runTest {
        suspend fun withBudget(change: (MonthlyBudgetDto) -> MonthlyBudgetDto): ByteArray =
            mutate { f -> f.copy(monthlyBudgets = f.monthlyBudgets.map { if (it.id == 1L) change(it) else it }) }

        assertInvalid(withBudget { it.copy(limitMinor = 0) }, BackupProblem.BudgetLimitNotPositive(1))
        assertInvalid(withBudget { it.copy(yearMonth = "2026-13") }, BackupProblem.InvalidYearMonth(1, "2026-13"))
        assertInvalid(withBudget { it.copy(yearMonth = "2026-1") }, BackupProblem.InvalidYearMonth(1, "2026-1"))
        assertInvalid(withBudget { it.copy(yearMonth = "12/2026") }, BackupProblem.InvalidYearMonth(1, "12/2026"))
        assertInvalid(withBudget { it.copy(categoryId = 999) }, BackupProblem.InvalidBudgetCategory(1, 999))
        assertInvalid(withBudget { it.copy(categoryId = 15) }, BackupProblem.InvalidBudgetCategory(1, 15))
        assertInvalid(
            mutate { f ->
                val first = f.monthlyBudgets.first()
                f.copy(monthlyBudgets = f.monthlyBudgets + first.copy(id = 99, limitMinor = 1))
            },
            BackupProblem.DuplicateBudgetKey(99, 1, "2026-12", "EUR"),
        )
    }

    @Test
    fun rejectedImport_afterARealChange_doesNotRevertIt() = runTest {
        val json = exportToBytes()
        AccountRepository(db, clock).insert(account("Added after export", "EUR"))
        val before = dump(db)
        val broken = BackupFormat.json.encodeToString(
            BackupFileDto.serializer(),
            decode(json).let { f -> f.copy(accounts = f.accounts.map { it.copy(currencyCode = "ZZZ") }) },
        ).encodeToByteArray()

        assertTrue(service.import(ByteArrayInputStream(broken)) is ImportResult.Invalid)

        assertEquals(before, dump(db))
        assertNotEquals(before.accounts.size, decode(json).accounts.size)
    }

    // endregion

    // region helpers

    private data class Dump(
        val accounts: List<AccountEntity>,
        val categories: List<CategoryEntity>,
        val transactions: List<TransactionEntity>,
        val monthlyBudgets: List<MonthlyBudgetEntity>,
        val recurringRules: List<RecurringRuleEntity>,
    )

    private suspend fun dump(target: AppDatabase): Dump {
        val dao = target.backupDao()
        return Dump(dao.allAccounts(), dao.allCategories(), dao.allTransactions(), dao.allMonthlyBudgets(), dao.allRecurringRules())
    }

    /** Every account's balance, archived ones included, computed in SQL as in section 5.1. */
    private fun balances(target: AppDatabase): List<Pair<Long, Long>> =
        target.openHelper.readableDatabase.query(
            """
            SELECT a.id,
              a.initial_balance_minor
                + COALESCE((SELECT SUM(CASE WHEN t.type = 'INCOME' THEN t.amount_minor ELSE -t.amount_minor END)
                            FROM transactions t WHERE t.account_id = a.id), 0)
                + COALESCE((SELECT SUM(COALESCE(t.target_amount_minor, t.amount_minor))
                            FROM transactions t WHERE t.type = 'TRANSFER' AND t.target_account_id = a.id), 0)
            FROM accounts a ORDER BY a.id
            """.trimIndent(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getLong(1))
            }
        }

    private fun newDatabase(): AppDatabase = DbTestSupport.inMemoryDatabase().also { otherDatabases += it }

    private suspend fun exportToBytes(): ByteArray =
        ByteArrayOutputStream().also { service.export(it) }.toByteArray()

    private fun decode(bytes: ByteArray): BackupFileDto =
        BackupFormat.json.decodeFromString(BackupFileDto.serializer(), bytes.decodeToString())

    /** The current export, changed as a typed file. */
    private suspend fun mutate(change: (BackupFileDto) -> BackupFileDto): ByteArray =
        BackupFormat.json.encodeToString(BackupFileDto.serializer(), change(decode(exportToBytes())))
            .encodeToByteArray()

    /** The current export, changed as a JSON tree. */
    private suspend fun mutateTree(change: (JsonObject) -> JsonObject): ByteArray {
        val root = BackupFormat.json.parseToJsonElement(exportToBytes().decodeToString()).jsonObject
        return change(root).toString().encodeToByteArray()
    }

    private suspend fun lastTransactionId(): Long = dump(db).transactions.maxOf { it.id }

    private suspend fun assertRejected(json: ByteArray, expected: ImportResult.Failure) {
        val before = dump(db)
        val beforeBalances = balances(db)

        assertEquals(expected, service.import(ByteArrayInputStream(json)))

        assertEquals(before, dump(db))
        assertEquals(beforeBalances, balances(db))
    }

    private suspend fun assertMalformed(json: ByteArray) {
        val before = dump(db)

        val result = service.import(ByteArrayInputStream(json))

        assertTrue("Expected Malformed, got $result", result is ImportResult.Malformed)
        assertEquals(before, dump(db))
    }

    private suspend fun assertInvalid(json: ByteArray, problem: BackupProblem) =
        assertRejected(json, ImportResult.Invalid(problem))

    private suspend fun assertInvalidTransaction(json: ByteArray, id: Long, reason: ValidationReason) =
        assertInvalid(json, BackupProblem.InvalidTransaction(id, reason))

    // endregion
}
