package com.truckbudget.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.truckbudget.app.data.backup.BackupProblem
import com.truckbudget.app.data.backup.BackupService
import com.truckbudget.app.data.backup.BackupTable
import com.truckbudget.app.data.backup.ImportResult
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.DbTestSupport
import com.truckbudget.app.data.db.DbTestSupport.awaitValue
import com.truckbudget.app.data.db.DbTestSupport.countRows
import com.truckbudget.app.data.settings.ThemeMode
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.ui.MainDispatcherRule
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var preferences: UserPreferencesRepository
    private lateinit var backupService: BackupService
    private lateinit var vm: SettingsViewModel

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        db = DbTestSupport.inMemoryDatabase()
        val clock = DbTestSupport.fixedClock()
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        preferences = UserPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = dataStoreScope) {
                File(temporaryFolder.root, "user_preferences.preferences_pb")
            },
        )
        backupService = BackupService(db, clock, Dispatchers.IO)
        vm = mainDispatcher.track(SettingsViewModel(preferences, backupService))
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        mainDispatcher.stopViewModels()
        db.close()
    }

    private fun TestScope.subscribe() {
        backgroundScope.launch(mainDispatcher.dispatcher) { vm.uiState.collect {} }
    }

    private suspend fun loaded(): SettingsUiState = vm.uiState.awaitValue { !it.isLoading }

    @Test
    fun preferences_areReactive_andUseTheFixedSupportedCurrency() = runTest {
        subscribe()
        assertEquals(ThemeMode.SYSTEM, loaded().themeMode)
        assertEquals("USD", loaded().defaultCurrencyCode)

        vm.setThemeMode(ThemeMode.DARK)
        vm.setDefaultCurrency("JPY")

        val changed = vm.uiState.awaitValue {
            !it.isLoading && it.themeMode == ThemeMode.DARK && it.defaultCurrencyCode == "JPY"
        }
        assertFalse(changed.biometricLockEnabled)
        assertEquals("JPY", preferences.userPreferences.first().defaultCurrencyCode)
    }

    @Test
    fun successfulAuthentication_isRequiredBeforeEnablingAndDisabling() = runTest {
        subscribe()
        loaded()

        vm.onBiometricAuthenticationSucceeded(true)
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)

        assertTrue(vm.beginBiometricChange(true))
        assertEquals(SettingsOperation.BIOMETRIC, vm.uiState.value.operation)
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)
        vm.onBiometricAuthenticationSucceeded(true)
        vm.uiState.awaitValue { it.biometricLockEnabled && it.operation == null }
        assertTrue(preferences.userPreferences.first().biometricLockEnabled)
        assertEquals(SettingsNotice.BiometricLockChanged(true), vm.uiState.value.notice)

        assertTrue(vm.beginBiometricChange(false))
        vm.onBiometricAuthenticationSucceeded(false)
        vm.uiState.awaitValue { !it.biometricLockEnabled && it.operation == null }
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)
    }

    @Test
    fun biometricCancellationFailureAndUnavailability_neverChangeThePreference() = runTest {
        subscribe()
        loaded()

        assertTrue(vm.beginBiometricChange(true))
        vm.onBiometricAuthenticationCancelled()
        assertNull(vm.uiState.value.operation)
        assertNull(vm.uiState.value.notice)
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)

        assertTrue(vm.beginBiometricChange(true))
        vm.onBiometricAuthenticationFailed()
        assertEquals(SettingsNotice.BiometricAuthenticationFailed, vm.uiState.value.notice)
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)

        assertTrue(vm.beginBiometricChange(true))
        vm.onBiometricUnavailable(BiometricAvailability.NONE_ENROLLED)
        assertEquals(
            SettingsNotice.BiometricUnavailable(BiometricAvailability.NONE_ENROLLED),
            vm.uiState.value.notice,
        )
        assertFalse(preferences.userPreferences.first().biometricLockEnabled)
    }

    @Test
    fun export_writesVersionedJson_reportsCounts_andUsesSuggestedName() = runTest {
        subscribe()
        loaded()
        val uri = Uri.parse("content://test/export.json")
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, output)

        assertTrue(vm.requestExport())
        assertFalse(vm.requestExport())
        vm.exportTo(context.contentResolver, uri)

        val state = vm.uiState.awaitValue { it.notice is SettingsNotice.ExportSucceeded }
        val notice = state.notice as SettingsNotice.ExportSucceeded
        assertEquals(db.countRows("categories").toInt(), notice.counts.categories)
        assertEquals(0, notice.counts.accounts)
        assertNull(state.operation)
        assertTrue(output.toString(Charsets.UTF_8.name()).contains("\"schemaVersion\":1"))
        assertEquals("truckbudget-backup-2026-12-12.json", vm.suggestedBackupFileName())
    }

    @Test
    fun documentCancellation_isNotFailure_andClearsOnlyItsOperation() = runTest {
        subscribe()
        loaded()

        assertTrue(vm.requestExport())
        vm.onDocumentPickerCancelled(SettingsOperation.EXPORT)
        assertEquals(SettingsNotice.ExportCancelled, vm.uiState.value.notice)
        assertNull(vm.uiState.value.operation)

        vm.requestImport()
        assertTrue(vm.confirmImport())
        vm.onDocumentPickerCancelled(SettingsOperation.IMPORT)
        assertEquals(SettingsNotice.ImportCancelled, vm.uiState.value.notice)
        assertNull(vm.uiState.value.operation)
    }

    @Test
    fun busyBackup_preventsDuplicateOrConflictingOperations() = runTest {
        subscribe()
        loaded()

        assertTrue(vm.requestExport())
        vm.requestImport()
        assertFalse(vm.uiState.value.showImportConfirmation)
        assertFalse(vm.beginBiometricChange(true))
        vm.setThemeMode(ThemeMode.DARK)

        assertEquals(ThemeMode.SYSTEM, preferences.userPreferences.first().themeMode)
        assertEquals(SettingsOperation.EXPORT, vm.uiState.value.operation)
    }

    @Test
    fun exportOpenFailure_isReadableAndLeavesPageIdle() = runTest {
        subscribe()
        loaded()
        assertTrue(vm.requestExport())

        vm.exportTo(context.contentResolver, Uri.parse("content://test/missing.json"))

        assertEquals(SettingsNotice.ExportFailed, vm.uiState.awaitValue {
            it.notice is SettingsNotice.ExportFailed
        }.notice)
        assertNull(vm.uiState.value.operation)
    }

    @Test
    fun import_successReplacesDataAndReportsCounts() = runTest {
        subscribe()
        loaded()
        val output = ByteArrayOutputStream()
        backupService.export(output)
        val bytes = output.toByteArray()
        val uri = Uri.parse("content://test/import.json")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) {
            ByteArrayInputStream(bytes)
        }

        vm.requestImport()
        assertTrue(vm.uiState.value.showImportConfirmation)
        assertTrue(vm.confirmImport())
        assertFalse(vm.uiState.value.showImportConfirmation)
        vm.importFrom(context.contentResolver, uri)

        val state = vm.uiState.awaitValue { it.notice is SettingsNotice.ImportSucceeded }
        val notice = state.notice as SettingsNotice.ImportSucceeded
        assertEquals(db.countRows("categories").toInt(), notice.counts.categories)
        assertNull(state.operation)
    }

    @Test
    fun malformedImport_keepsCurrentData() = runTest {
        subscribe()
        loaded()
        val before = db.countRows("categories")
        val uri = Uri.parse("content://test/bad.json")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream("not json".toByteArray()))

        vm.requestImport()
        assertTrue(vm.confirmImport())
        vm.importFrom(context.contentResolver, uri)

        val state = vm.uiState.awaitValue { it.notice is SettingsNotice.ImportFailed }
        val failure = (state.notice as SettingsNotice.ImportFailed).failure
        assertTrue(failure is ImportResult.Malformed)
        assertEquals(before, db.countRows("categories"))
        assertNull(state.operation)
    }

    @Test
    fun invalidImport_retainsTableAndIdContext_andRollsBack() = runTest {
        subscribe()
        loaded()
        val before = db.countRows("categories")
        val account = """
            {"id":1,"name":"Cash","type":"CASH","currency_code":"USD",
            "initial_balance_minor":0,"is_archived":false,"created_at_utc":1}
        """.trimIndent()
        val json = """
            {"schemaVersion":1,"exportedAtUtc":0,"accounts":[$account,$account],
            "categories":[],"transactions":[],"monthlyBudgets":[]}
        """.trimIndent()
        val uri = Uri.parse("content://test/duplicate.json")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(json.toByteArray()))

        vm.requestImport()
        assertTrue(vm.confirmImport())
        vm.importFrom(context.contentResolver, uri)

        val state = vm.uiState.awaitValue { it.notice is SettingsNotice.ImportFailed }
        val failure = (state.notice as SettingsNotice.ImportFailed).failure
        assertEquals(
            ImportResult.Invalid(BackupProblem.DuplicateId(BackupTable.ACCOUNTS, 1L)),
            failure,
        )
        assertEquals(before, db.countRows("categories"))
        assertEquals(0L, db.countRows("accounts"))
    }
}
