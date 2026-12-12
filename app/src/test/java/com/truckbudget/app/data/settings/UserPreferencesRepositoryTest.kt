package com.truckbudget.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import app.cash.turbine.test
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Builds the repository from a DataStore in a temporary directory, without Hilt. */
class UserPreferencesRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = dataStoreScope) {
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
}
