// app/src/main/kotlin/com/securekeyboard/app/ui/components/HandshakeAuthGate.kt

package com.securekeyboard.app.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.securekeyboard.app.session.BiometricGateActivity
import com.securekeyboard.app.session.BiometricGateChannel
import com.securekeyboard.app.session.BiometricUnlockOutcome
import com.securekeyboard.app.session.EntryController
import com.securekeyboard.app.session.SecurityLevel

/**
 * Handshake-specific auth gate (doc section 5): unlike generic critical actions (biometrics-only on
 * Low/Medium, passphrase on High), touching the identity key always requires the real passphrase on
 * Medium too — the one documented exception to Medium's "biometrics only" pattern. Low still has no
 * prompt at all ("" passphrase, DB_KEY already cached).
 */
@Composable
fun HandshakeAuthGate(
    level: SecurityLevel,
    entryController: EntryController,
    onReady: (passphrase: String, freshKeyForHigh: ByteArray?) -> Unit,
    onError: (String) -> Unit,
    onCancelled: () -> Unit
) {
    val context = LocalContext.current

    when (level) {
        SecurityLevel.LOW -> {
            LaunchedEffect(Unit) { onReady("", null) }
        }
        SecurityLevel.MEDIUM -> {
            var passphrase by remember { mutableStateOf("") }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PassphraseField(value = passphrase, onValueChange = { passphrase = it })
                Button(onClick = { onReady(passphrase, null) }) { Text("Continue") }
            }
        }
        SecurityLevel.HIGH -> {
            var passphrase by remember { mutableStateOf("") }
            var submitted by remember { mutableStateOf(false) }

            if (!submitted) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PassphraseField(value = passphrase, onValueChange = { passphrase = it })
                    Button(onClick = { submitted = true }) { Text("Continue") }
                }
            } else {
                Text("Verifying...")
                LaunchedEffect(Unit) {
                    try {
                        val innerWrapped = entryController.resolveInnerWrapped(passphrase)
                        val cipher = entryController.buildDecryptCipher(innerWrapped.iv)

                        val deferred = BiometricGateChannel.request(cipher)
                        context.startActivity(
                            Intent(context, BiometricGateActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )

                        when (val outcome = deferred.await()) {
                            is BiometricUnlockOutcome.Success -> {
                                val authenticatedCipher = outcome.authenticatedCipher
                                if (authenticatedCipher == null) {
                                    onError("No authenticated cipher")
                                } else {
                                    val freshKey =
                                        com.securekeyboard.corestorage.DbKeyProvider()
                                            .unwrap(authenticatedCipher, innerWrapped)
                                    onReady(passphrase, freshKey)
                                }
                            }
                            is BiometricUnlockOutcome.Failure -> onError(outcome.message)
                            is BiometricUnlockOutcome.Cancelled -> onCancelled()
                        }
                    } catch (e: javax.crypto.AEADBadTagException) {
                        onError("Incorrect passphrase")
                    } catch (e: Exception) {
                        onError(e.message ?: "Unknown error")
                    }
                }
            }
        }
    }
}