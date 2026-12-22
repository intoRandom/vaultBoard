// core-keystore/src/main/kotlin/com/vaultboard/corekeystore/BiometricUnlock.kt

package com.vaultboard.corekeystore

import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

sealed class BiometricUnlockResult {
    data class Success(val authenticatedCipher: Cipher) : BiometricUnlockResult()
    object SimpleSuccess : BiometricUnlockResult()
    /** [message]: texto del sistema, ya traducido; null si el fallo es interno. */
    data class Failure(val message: String?) : BiometricUnlockResult()
    object Cancelled : BiometricUnlockResult()
}

/**
 * Drives a single BiometricPrompt authentication over a not-yet-used decrypt
 * Cipher (created via IdentityKeystoreWrapper.createDecryptCipher). On
 * success, the returned Cipher is authenticated and safe to pass into
 * finishUnwrap()/AuthenticatedKeyAgreement — callers must not reuse it beyond
 * that single operation.
 *
 * This is the only place in the app that talks to BiometricPrompt directly,
 * keeping the Android-specific auth mechanics out of core-session (rules) and
 * out of feature screens (it is driven through BiometricGateActivity).
 */
object BiometricUnlock {

    suspend fun authenticate(
        activity: FragmentActivity,
        cipherToAuthenticate: Cipher,
        title: String,
        subtitle: String? = null
    ): BiometricUnlockResult = suspendCoroutine { continuation ->

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authenticatedCipher = result.cryptoObject?.cipher
                if (authenticatedCipher != null) {
                    continuation.resume(BiometricUnlockResult.Success(authenticatedCipher))
                } else {
                    continuation.resume(
                        BiometricUnlockResult.Failure(null)
                    )
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val result = if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    BiometricUnlockResult.Cancelled
                } else {
                    BiometricUnlockResult.Failure(errString.toString())
                }
                continuation.resume(result)
            }

            override fun onAuthenticationFailed() {
                // A single failed attempt (e.g. fingerprint not recognized) —
                // the prompt stays open for retry, so we don't resume here.
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .apply { subtitle?.let { setSubtitle(it) } }
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        val prompt = BiometricPrompt(
            activity,
            androidx.core.content.ContextCompat.getMainExecutor(activity),
            callback
        )

        try {
            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipherToAuthenticate))
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }

    /**
     * Lightweight confirmation with no CryptoObject — doesn't touch Keystore, doesn't produce an
     * authenticated Cipher. Used for the "device owner" check on Low/Medium critical actions where
     * the DB_KEY is already cached and nothing needs to be unwrapped; biometrics here is purely a
     * presence check, not a decryption gate.
     */
    suspend fun authenticateSimple(
        activity: FragmentActivity,
        title: String,
        subtitle: String? = null
    ): BiometricUnlockResult = suspendCoroutine { continuation ->

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                continuation.resume(BiometricUnlockResult.SimpleSuccess)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val result = if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    BiometricUnlockResult.Cancelled
                } else {
                    BiometricUnlockResult.Failure(errString.toString())
                }
                continuation.resume(result)
            }

            override fun onAuthenticationFailed() {
                // Stays open for retry.
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .apply { subtitle?.let { setSubtitle(it) } }
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        val prompt = BiometricPrompt(
            activity,
            androidx.core.content.ContextCompat.getMainExecutor(activity),
            callback
        )

        try {
            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }
}
