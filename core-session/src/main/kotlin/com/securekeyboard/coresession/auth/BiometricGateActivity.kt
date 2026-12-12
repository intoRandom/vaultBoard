// core-session/src/main/kotlin/com/securekeyboard/coresession/auth/BiometricGateActivity.kt

package com.securekeyboard.coresession.auth

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.securekeyboard.corekeystore.BiometricUnlock
import com.securekeyboard.corekeystore.BiometricUnlockResult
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cipher = BiometricGateChannel.takeCipher()

        lifecycleScope.launch {
            val outcome =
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

            BiometricGateChannel.resolve(outcome)
            finish()
        }
    }
}