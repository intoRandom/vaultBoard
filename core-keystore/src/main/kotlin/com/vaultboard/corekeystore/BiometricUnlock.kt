// core-keystore/src/main/kotlin/com/vaultboard/corekeystore/BiometricUnlock.kt

package com.vaultboard.corekeystore

import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

sealed class BiometricUnlockResult {
    /** [authenticatedCipher]: never null if one was requested to be authenticated. */
    data class Success(val authenticatedCipher: Cipher?) : BiometricUnlockResult()
    /** [message]: system text, already translated; null if the failure is internal. */
    data class Failure(val message: String?) : BiometricUnlockResult()
    object Cancelled : BiometricUnlockResult()
}

/** The only place that talks to BiometricPrompt; screens get here through BiometricGateActivity. */
object BiometricUnlock {

    /**
     * With [cipher] (from IdentityKeystoreWrapper, unused) it authorizes a single operation with the
     * Keystore key. Without it, it only confirms that the phone's owner is present, without opening anything.
     * [description]: what is being confirmed, inside the system prompt, which other apps cannot change.
     * Cancelling the coroutine, on the main thread, closes the prompt.
     */
    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        cipher: Cipher?,
        description: String? = null
    ): BiometricUnlockResult = suspendCancellableCoroutine { continuation ->

        // onAuthenticationFailed is not handled: it is a failed attempt and the prompt stays open.
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authenticated = result.cryptoObject?.cipher
                continuation.resume(
                    if (cipher != null && authenticated == null) BiometricUnlockResult.Failure(null)
                    else BiometricUnlockResult.Success(authenticated)
                )
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                continuation.resume(
                    if (cancelled) BiometricUnlockResult.Cancelled
                    else BiometricUnlockResult.Failure(errString.toString())
                )
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setDescription(description)
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build()
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        continuation.invokeOnCancellation { prompt.cancelAuthentication() }

        try {
            if (cipher != null) prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
            else prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }
}
