// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricGateActivity.kt

package com.vaultboard.coresession.auth

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.vaultboard.corei18n.R
import com.vaultboard.corekeystore.BiometricUnlock
import com.vaultboard.corekeystore.BiometricUnlockResult
import com.vaultboard.coresession.lifecycle.LockException
import com.vaultboard.coresession.lifecycle.blockCaptures
import com.vaultboard.coresession.lifecycle.blockOverlays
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
internal class BiometricGateActivity : FragmentActivity() {

    private var resolved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockCaptures(true)
        window.blockOverlays()

        val request = BiometricGateChannel.currentRequest()
        val cipher = request?.cipher

        val prompt = lifecycleScope.launch {
            val outcome =
                try {
                    BiometricUnlock.authenticate(
                        this@BiometricGateActivity,
                        title = request?.text?.title ?: getString(
                            if (cipher != null) R.string.biometric_unlock_title else R.string.biometric_confirm_title
                        ),
                        cipher = cipher,
                        description = request?.text?.description
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    BiometricUnlockResult.Failure(null)
                }
            resolved = true
            BiometricGateChannel.resolve(outcome)
            finish()
        }
        lifecycleScope.launch {
            LockException.revocations.collect {
                prompt.cancel() // also closes the system prompt
                finish()
            }
        }
    }

    /** Closed without an answer (e.g. by the system): releases whoever is waiting instead of hanging them. */
    override fun onDestroy() {
        if (isFinishing && !resolved) BiometricGateChannel.resolve(BiometricUnlockResult.Cancelled)
        super.onDestroy()
    }
}
