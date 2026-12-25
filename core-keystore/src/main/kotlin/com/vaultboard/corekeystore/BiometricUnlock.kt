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
    /** [authenticatedCipher]: nunca es null si se pidió autenticar uno. */
    data class Success(val authenticatedCipher: Cipher?) : BiometricUnlockResult()
    /** [message]: texto del sistema, ya traducido; null si el fallo es interno. */
    data class Failure(val message: String?) : BiometricUnlockResult()
    object Cancelled : BiometricUnlockResult()
}

/** Único sitio que habla con BiometricPrompt; las pantallas llegan aquí a través de BiometricGateActivity. */
object BiometricUnlock {

    /**
     * Con [cipher] (de IdentityKeystoreWrapper, sin usar) autoriza una sola operación con la clave de
     * Keystore. Sin él solo confirma que está el dueño del teléfono, sin abrir nada.
     * [description]: qué se confirma, dentro del aviso del sistema, que otras apps no pueden cambiar.
     * Cancelar la corrutina, en el hilo principal, cierra el aviso.
     */
    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        cipher: Cipher?,
        description: String? = null
    ): BiometricUnlockResult = suspendCancellableCoroutine { continuation ->

        // onAuthenticationFailed no se trata: es un intento fallido y el aviso sigue abierto.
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
