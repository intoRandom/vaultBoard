// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricGateActivity.kt

package com.vaultboard.coresession.auth

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.vaultboard.corekeystore.BiometricUnlock
import com.vaultboard.corekeystore.BiometricUnlockResult
import javax.crypto.Cipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Translucent trampoline (theme: Theme.Transparent, no layout) so the IME/host app underneath stays
 * visually intact. Runs one BiometricPrompt, reports the outcome via BiometricGateChannel, and
 * finishes itself immediately.
 *
 * Null cipher means a plain "device owner" confirmation (Low/Medium critical action) —
 * no CryptoObject, no Keystore operation, just presence check. Non-null cipher means an actual
 * unwrap/unlock gate (entry flow or High-level critical action).
 */
class BiometricGateActivity : FragmentActivity() {

    private var resolved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cipher = BiometricGateChannel.takeCipher()

        lifecycleScope.launch {
            val outcome =
                try {
                    authenticate(cipher)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    BiometricUnlockOutcome.Failure(e.message ?: "Biometric prompt failed")
                }
            resolved = true
            BiometricGateChannel.resolve(outcome)
            finish()
        }
    }

    /** Cerrada sin respuesta (p. ej. por el sistema): libera a quien espera en vez de colgarlo. */
    override fun onDestroy() {
        if (isFinishing && !resolved) BiometricGateChannel.resolve(BiometricUnlockOutcome.Cancelled)
        super.onDestroy()
    }

    private suspend fun authenticate(cipher: Cipher?): BiometricUnlockOutcome =
        if (cipher != null) {
            when (val result =
                            BiometricUnlock.authenticate(
                                    this@BiometricGateActivity,
                                    cipher,
                                    title = "Confirm identity"
                            )
            ) {
                is BiometricUnlockResult.Success ->
                        BiometricUnlockOutcome.Success(result.authenticatedCipher)
                is BiometricUnlockResult.SimpleSuccess ->
                        BiometricUnlockOutcome.Failure("Unexpected result for cipher gate")
                is BiometricUnlockResult.Failure ->
                        BiometricUnlockOutcome.Failure(result.message)
                is BiometricUnlockResult.Cancelled -> BiometricUnlockOutcome.Cancelled
            }
        } else {
            when (val result =
                            BiometricUnlock.authenticateSimple(
                                    this@BiometricGateActivity,
                                    title = "Confirm it's you"
                            )
            ) {
                is BiometricUnlockResult.SimpleSuccess ->
                        BiometricUnlockOutcome.Success(null)
                is BiometricUnlockResult.Failure ->
                        BiometricUnlockOutcome.Failure(result.message)
                is BiometricUnlockResult.Cancelled -> BiometricUnlockOutcome.Cancelled
                is BiometricUnlockResult.Success ->
                        BiometricUnlockOutcome.Failure("Unexpected cipher for simple gate")
            }
        }
}
