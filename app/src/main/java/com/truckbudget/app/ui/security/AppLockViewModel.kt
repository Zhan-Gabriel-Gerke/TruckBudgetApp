package com.truckbudget.app.ui.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.truckbudget.app.data.settings.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A biometric failure that the locked page can explain to the user. */
enum class AppLockError {
    UNAVAILABLE,
    AUTHENTICATION_FAILED,
}

/**
 * The session's app-lock state. Content stays hidden until preferences have been read, so a locked
 * installation never draws its ledger before the first DataStore emission arrives.
 */
data class AppLockUiState(
    val isReady: Boolean = false,
    val isLocked: Boolean = true,
    val authenticationRequestPending: Boolean = false,
    val error: AppLockError? = null,
)

/**
 * Owns authentication for one activity ViewModel lifetime, which normally means one process run.
 * Backgrounding invalidates the session; a configuration change does not call [onAppBackgrounded].
 */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val mutableUiState = MutableStateFlow(AppLockUiState())
    val uiState: StateFlow<AppLockUiState> = mutableUiState.asStateFlow()

    private var lockEnabled = false
    private var unlockedForSession = false
    private var preferencesReady = false
    private var previousLockEnabled: Boolean? = null
    private var inForeground = false

    init {
        viewModelScope.launch {
            userPreferencesRepository.userPreferences.collect { preferences ->
                val previous = previousLockEnabled
                lockEnabled = preferences.biometricLockEnabled

                // Settings authenticates before writing this flag. That enable transition must not
                // instantly cover the Settings page with the lock screen the user just passed.
                if (previous == false && lockEnabled && inForeground) {
                    unlockedForSession = true
                } else if (!lockEnabled) {
                    unlockedForSession = false
                }

                previousLockEnabled = lockEnabled
                preferencesReady = true
                mutableUiState.update { state ->
                    val locked = lockEnabled && !unlockedForSession
                    state.copy(
                        isReady = true,
                        isLocked = locked,
                        authenticationRequestPending = locked &&
                            (state.authenticationRequestPending || previous == null),
                        error = if (locked) state.error else null,
                    )
                }
            }
        }
    }

    /** Called from `onStart`; requests the initial or returning-from-background prompt. */
    fun onAppForegrounded() {
        inForeground = true
        requestAuthenticationIfLocked()
    }

    /** Called from `onStop`, except when the activity is only changing configuration. */
    fun onAppBackgrounded() {
        inForeground = false
        unlockedForSession = false
        mutableUiState.update { state ->
            state.copy(
                isLocked = preferencesReady && lockEnabled,
                authenticationRequestPending = preferencesReady && lockEnabled,
                error = null,
            )
        }
    }

    /** The locked page's Unlock action. Cancellation does not automatically retry. */
    fun requestAuthentication() {
        requestAuthenticationIfLocked()
    }

    /**
     * Atomically consumes the activity's request to show one BiometricPrompt. A cancelled prompt
     * leaves no pending request, so it cannot cause an authentication loop.
     */
    fun consumeAuthenticationRequest(): Boolean {
        val state = mutableUiState.value
        if (!state.isReady || !state.isLocked || !state.authenticationRequestPending || !inForeground) {
            return false
        }
        mutableUiState.update { it.copy(authenticationRequestPending = false) }
        return true
    }

    fun onAuthenticationSucceeded() {
        // Ignore a late callback after the activity has moved to the background.
        if (!inForeground || !lockEnabled) return
        unlockedForSession = true
        mutableUiState.update {
            it.copy(
                isLocked = false,
                authenticationRequestPending = false,
                error = null,
            )
        }
    }

    /** `null` for user cancellation, which needs no error copy and no automatic retry. */
    fun onAuthenticationFailed(error: AppLockError?) {
        if (!lockEnabled) return
        unlockedForSession = false
        mutableUiState.update {
            it.copy(
                isLocked = true,
                authenticationRequestPending = false,
                error = error,
            )
        }
    }

    private fun requestAuthenticationIfLocked() {
        if (!preferencesReady || !lockEnabled || unlockedForSession || !inForeground) return
        mutableUiState.update {
            it.copy(
                isLocked = true,
                authenticationRequestPending = true,
                error = null,
            )
        }
    }
}
