package com.truckbudget.app.ui.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.truckbudget.app.data.settings.UserPreferencesRepository
import com.truckbudget.app.ui.MainDispatcherRule
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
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

class AppLockViewModelTest {

    @get:Rule(order = 0)
    val temporaryFolder = TemporaryFolder()

    @get:Rule(order = 1)
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        dataStoreScope = CoroutineScope(SupervisorJob() + mainDispatcherRule.dispatcher)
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
    fun lockDisabled_unlocksAfterPreferencesAreRead() = runTest {
        val viewModel = viewModel()
        viewModel.onAppForegrounded()

        val state = viewModel.uiState.first { it.isReady }

        assertFalse(state.isLocked)
        assertFalse(state.authenticationRequestPending)
        assertFalse(viewModel.consumeAuthenticationRequest())
    }

    @Test
    fun lockEnabledAtProcessStart_locksAndRequestsOnePrompt() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()

        val state = viewModel.uiState.first { it.isReady }

        assertTrue(state.isLocked)
        assertTrue(state.authenticationRequestPending)
        assertTrue(viewModel.consumeAuthenticationRequest())
        assertFalse(viewModel.consumeAuthenticationRequest())
        assertFalse(viewModel.uiState.value.authenticationRequestPending)
    }

    @Test
    fun successfulAuthentication_unlocksForThisSession() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.consumeAuthenticationRequest()

        viewModel.onAuthenticationSucceeded()

        assertFalse(viewModel.uiState.value.isLocked)
        assertNull(viewModel.uiState.value.error)
        viewModel.onAppForegrounded()
        assertFalse(viewModel.uiState.value.authenticationRequestPending)
    }

    @Test
    fun cancellation_staysLockedWithoutAnAutomaticRetry() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.consumeAuthenticationRequest()

        viewModel.onAuthenticationFailed(error = null)

        assertTrue(viewModel.uiState.value.isLocked)
        assertFalse(viewModel.uiState.value.authenticationRequestPending)
        assertNull(viewModel.uiState.value.error)

        viewModel.requestAuthentication()
        assertTrue(viewModel.consumeAuthenticationRequest())
    }

    @Test
    fun authenticationFailure_isShownAndCanBeRetried() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.consumeAuthenticationRequest()

        viewModel.onAuthenticationFailed(AppLockError.AUTHENTICATION_FAILED)

        assertEquals(AppLockError.AUTHENTICATION_FAILED, viewModel.uiState.value.error)
        viewModel.requestAuthentication()
        assertNull(viewModel.uiState.value.error)
        assertTrue(viewModel.consumeAuthenticationRequest())
    }

    @Test
    fun backgrounding_relocksAndForegroundingRequestsAuthentication() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.onAuthenticationSucceeded()
        assertFalse(viewModel.uiState.value.isLocked)

        viewModel.onAppBackgrounded()

        assertTrue(viewModel.uiState.value.isLocked)
        assertTrue(viewModel.uiState.value.authenticationRequestPending)
        viewModel.onAppForegrounded()
        assertTrue(viewModel.consumeAuthenticationRequest())
    }

    @Test
    fun enablingFromSettings_doesNotImmediatelyLockTheAuthenticatedSession() = runTest {
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }

        repository.setBiometricLockEnabled(true)
        mainDispatcherRule.dispatcher.scheduler.advanceUntilIdle()
        val state = viewModel.uiState.value

        assertFalse(state.isLocked)
        assertFalse(state.authenticationRequestPending)
    }

    @Test
    fun enableWrittenWhileBackgrounded_stillLocksOnReturn() = runTest {
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.onAppBackgrounded()

        repository.setBiometricLockEnabled(true)
        mainDispatcherRule.dispatcher.scheduler.advanceUntilIdle()
        viewModel.onAppForegrounded()

        assertTrue(viewModel.uiState.value.isLocked)
        assertTrue(viewModel.uiState.value.authenticationRequestPending)
    }

    @Test
    fun disablingLock_unlocksAndClearsErrors() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.onAuthenticationFailed(AppLockError.UNAVAILABLE)

        repository.setBiometricLockEnabled(false)
        val state = viewModel.uiState.first { !it.isLocked }

        assertFalse(state.authenticationRequestPending)
        assertNull(state.error)
    }

    @Test
    fun lateSuccessWhileBackgrounded_doesNotUnlock() = runTest {
        repository.setBiometricLockEnabled(true)
        val viewModel = viewModel()
        viewModel.onAppForegrounded()
        viewModel.uiState.first { it.isReady }
        viewModel.onAppBackgrounded()

        viewModel.onAuthenticationSucceeded()

        assertTrue(viewModel.uiState.value.isLocked)
        assertTrue(viewModel.uiState.value.authenticationRequestPending)
    }

    private fun viewModel() = AppLockViewModel(repository)
}
