// app/src/main/kotlin/com/securekeyboard/app/session/BiometricGateActivity.kt

package com.securekeyboard.app.session

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.fragment.app.FragmentActivity
import com.securekeyboard.corekeystore.BiometricUnlock
import com.securekeyboard.corekeystore.BiometricUnlockResult
import kotlinx.coroutines.launch

/**
 * Translucent trampoline (theme: Theme.Transparent, no layout) so the IME/host app underneath stays
 * visually intact — mirrors Gboard's settings-panel behavior. Runs one BiometricPrompt, reports the
 * outcome via BiometricGateChannel, and finishes itself immediately.
 *
 * The cipher (if any) was placed in BiometricGateChannel by the caller before starting this
 * Activity; null cipher means a plain identity confirmation with no CryptoObject (used only for the
 * very first app-entry gate, before any Keystore operation is needed).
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
                                                title = "Confirmar identidad"
                                        )
                        ) {
                            is BiometricUnlockResult.Success ->
                                    BiometricUnlockOutcome.Success(result.authenticatedCipher)
                            is BiometricUnlockResult.Failure ->
                                    BiometricUnlockOutcome.Failure(result.message)
                            is BiometricUnlockResult.Cancelled -> BiometricUnlockOutcome.Cancelled
                        }
                    } else {
                        // Plain confirmation path would need a no-CryptoObject BiometricPrompt
                        // variant;
                        // see open question below.
                        BiometricUnlockOutcome.Failure("No cipher provided")
                    }

            BiometricGateChannel.resolve(outcome)
            finish()
        }
    }
}
