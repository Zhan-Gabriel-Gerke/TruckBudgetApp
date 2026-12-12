package com.truckbudget.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Builds the repository from a DataStore in a temporary directory, without Hilt. */
class UserPreferencesRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) {
            File(temporaryFolder.root, "user_preferences.preferences_pb")
        }
        repository = UserPreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
    }

    @Test
    fun firstEmission_isTheDefaultSettings() = runTest {
        repository.userPreferences.test {
            val preferences = awaitItem()

            assertEquals(ThemeMode.SYSTEM, preferences.themeMode)
            assertEquals("USD", preferences.defaultCurrencyCode)
            assertFalse(preferences.biometricLockEnabled)
            assertEquals(
                UserPreferences(
                    themeMode = ThemeMode.SYSTEM,
                    defaultCurrencyCode = "USD",
                    biometricLockEnabled = false,
                ),
                preferences,
            )
        }
    }

    @Test
    fun setThemeMode_emitsTheNewThemeMode() = runTest {
        repository.userPreferences.test {
            assertEquals(ThemeMode.SYSTEM, awaitItem().themeMode)

            repository.setThemeMode(ThemeMode.DARK)

            val preferences = awaitItem()
            assertEquals(ThemeMode.DARK, preferences.themeMode)
            assertEquals("USD", preferences.defaultCurrencyCode)
            assertFalse(preferences.biometricLockEnabled)
        }
    }

    @Test
    fun setThemeMode_eachModeIsStoredAndReadBack() = runTest {
        ThemeMode.entries.forEach { mode ->
            repository.setThemeMode(mode)

            assertEquals(mode, repository.userPreferences.first().themeMode)
        }
    }

    @Test
    fun setDefaultCurrencyCode_storesASupportedCode() = runTest {
        repository.setDefaultCurrencyCode("EUR")

        val preferences = repository.userPreferences.first()
        assertEquals("EUR", preferences.defaultCurrencyCode)
        assertEquals(ThemeMode.SYSTEM, preferences.themeMode)
        assertFalse(preferences.biometricLockEnabled)
    }

    @Test
    fun setDefaultCurrencyCode_normalizesCaseAndWhitespace() = runTest {
        repository.setDefaultCurrencyCode(" jpy ")

        assertEquals("JPY", repository.userPreferences.first().defaultCurrencyCode)
        assertEquals("JPY", dataStore.data.first()[CURRENCY_KEY])
    }

    @Test
    fun setDefaultCurrencyCode_rejectsUnsupportedCodesAndKeepsTheStoredOne() = runTest {
        repository.setDefaultCurrencyCode("GBP")

        listOf("ABC", "", "EU", "EURO", "XXX", "HRK").forEach { code ->
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.setDefaultCurrencyCode(code) }
            }
        }

        assertEquals("GBP", repository.userPreferences.first().defaultCurrencyCode)
    }

    @Test
    fun setBiometricLockEnabled_storesTheFlagBothWays() = runTest {
        repository.setBiometricLockEnabled(true)
        assertTrue(repository.userPreferences.first().biometricLockEnabled)

        repository.setBiometricLockEnabled(false)
        assertFalse(repository.userPreferences.first().biometricLockEnabled)
    }

    @Test
    fun setters_doNotOverwriteEachOther() = runTest {
        repository.setThemeMode(ThemeMode.LIGHT)
        repository.setDefaultCurrencyCode("KWD")
        repository.setBiometricLockEnabled(true)

        assertEquals(
            UserPreferences(
                themeMode = ThemeMode.LIGHT,
                defaultCurrencyCode = "KWD",
                biometricLockEnabled = true,
            ),
            repository.userPreferences.first(),
        )
    }

    @Test
    fun storedUnsupportedCurrency_readsAsTheDefault() = runTest {
        dataStore.edit { prefs -> prefs[CURRENCY_KEY] = "eur" }
        assertEquals("USD", repository.userPreferences.first().defaultCurrencyCode)

        dataStore.edit { prefs -> prefs[CURRENCY_KEY] = "NOPE" }
        assertEquals("USD", repository.userPreferences.first().defaultCurrencyCode)
    }

    @Test
    fun storedUnknownThemeName_readsAsSystem() = runTest {
        dataStore.edit { prefs -> prefs[stringPreferencesKey("theme_mode")] = "SEPIA" }

        assertEquals(ThemeMode.SYSTEM, repository.userPreferences.first().themeMode)
    }

    private companion object {
        val CURRENCY_KEY = stringPreferencesKey("default_currency_code")
    }
}
