package com.truckbudget.app.ui.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Why a strong biometric prompt cannot be shown, for an actionable settings message. */
enum class BiometricAvailability {
    AVAILABLE,
    NO_HARDWARE,
    NONE_ENROLLED,
    HARDWARE_UNAVAILABLE,
    SECURITY_UPDATE_REQUIRED,
    UNSUPPORTED,
}

sealed interface BiometricPromptResult {
    data object Success : BiometricPromptResult

    /** The person cancelled, pressed the negative button, or dismissed the prompt. */
    data object Cancelled : BiometricPromptResult

    /** A non-cancellation prompt error, including temporary or permanent lockout. */
    data object Failed : BiometricPromptResult
}

/**
 * Activity/prompt bridge for AndroidX BiometricPrompt. It deliberately accepts only
 * [BiometricManager.Authenticators.BIOMETRIC_STRONG]: a device PIN, password, pattern, weak
 * biometric, or network flow is never a substitute. The helper owns no preference and no app-lock
 * policy, so startup locking and Settings can share exactly the same authentication rules.
 */
class StrongBiometricAuthenticator @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val biometricManager = BiometricManager.from(context)

    fun availability(): BiometricAvailability = when (
        biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    ) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HARDWARE_UNAVAILABLE
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            BiometricAvailability.SECURITY_UPDATE_REQUIRED
        else -> BiometricAvailability.UNSUPPORTED
    }

    /**
     * Shows one strong-biometric prompt on [activity]. Results arrive on the main executor.
     * Call [availability] first to distinguish setup/hardware actions from prompt failures.
     * The returned prompt can be cancelled by an activity owner when it moves to the background.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onResult: (BiometricPromptResult) -> Unit,
    ): BiometricPrompt {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(BiometricPromptResult.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onResult(
                    if (cancelled) BiometricPromptResult.Cancelled else BiometricPromptResult.Failed,
                )
            }

            override fun onAuthenticationFailed() {
                // A non-matching attempt leaves the system prompt open; it is not a final result.
            }
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setConfirmationRequired(true)
            .build()
        prompt.authenticate(promptInfo)
        return prompt
    }
}

/** Finds the FragmentActivity required by AndroidX BiometricPrompt through context wrappers. */
tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

/** Opens strong-biometric enrolment where Android provides it, with security settings as fallback. */
fun FragmentActivity.openBiometricSecuritySettings() {
    val enroll = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(android.provider.Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
            android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
        )
    } else {
        Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
    }
    runCatching { startActivity(enroll) }.onFailure {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }
    }
}
