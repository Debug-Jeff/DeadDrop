package io.github.debugjeff.deaddrop.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface BiometricResult {
    data object Success : BiometricResult

    /** User backed out or tapped "use PIN instead" - not an error, just route to PIN entry. */
    data object Cancelled : BiometricResult
    data class Failed(val errorCode: Int, val message: String) : BiometricResult
}

/**
 * Class3 (BIOMETRIC_STRONG) biometric gate. Deliberately does not allow
 * DEVICE_CREDENTIAL as a fallback authenticator - falling back to the OS
 * lock PIN would blur the app's own PIN into the device's, so any biometric
 * failure or unavailability instead routes to the app-specific PIN screen.
 */
class BiometricAuthenticator(private val activity: FragmentActivity) {

    fun isAvailable(): Boolean =
        BiometricManager.from(activity)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    suspend fun authenticate(
        title: String,
        subtitle: String? = null,
    ): BiometricResult = suspendCancellableCoroutine { continuation ->
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (continuation.isActive) continuation.resume(BiometricResult.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (!continuation.isActive) return
                val result = when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED,
                    -> BiometricResult.Cancelled
                    else -> BiometricResult.Failed(errorCode, errString.toString())
                }
                continuation.resume(result)
            }

            override fun onAuthenticationFailed() {
                // A single rejected attempt (e.g. wrong finger). The system
                // prompt stays open for retry, so don't resolve yet.
            }
        }

        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .apply { subtitle?.let(::setSubtitle) }
            .setNegativeButtonText("Use PIN instead")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        prompt.authenticate(promptInfo)
    }
}
