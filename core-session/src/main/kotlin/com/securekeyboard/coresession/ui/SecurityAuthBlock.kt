// core-session/src/main/kotlin/com/securekeyboard/coresession/ui/SecurityAuthBlock.kt

package com.securekeyboard.coresession.ui

import com.securekeyboard.coresession.auth.BiometricGateActivity
import com.securekeyboard.coresession.auth.BiometricGateChannel
import com.securekeyboard.coresession.auth.BiometricUnlockOutcome
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.auth.PassphraseValidator
import com.securekeyboard.coreui.components.PassphraseField

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.corekeystore.WrappedKeyMaterial
import com.securekeyboard.corestorage.DbKeyProvider

/**
 * Single, mode-driven auth block reused across setup, security changes, and critical actions (doc:
 * "siempre se muestran todos los bloques que se requiera, sin pasos"). All applicable fields render
 * at once; a single button runs, in order: validate new passphrase (if shown) -> resolve current
 * envelope (if shown) -> biometric gate (cipher-based if Low/Medium+New or High; simple if
 * Low/Medium critical action) -> onReady with whatever was resolved.
 *
 * High always re-derives DB_KEY fresh (doc: never cached beyond a single operation) via passphrase
 * + cipher-biometric, the same pair regardless of which screen is using this block.
 */
enum class AuthBlockMode {
    SETUP_NEW,
    LOGIN,
    CHANGE_SECURITY,
    CRITICAL_ACTION
}


sealed class AuthBlockResult {
    data class Ready(
            val currentPassphrase: String,
            val newPassphrase: String?,
            val authenticatedCipher: javax.crypto.Cipher?,
            val currentInnerWrapped: WrappedKeyMaterial?,
            val freshDbKey: ByteArray?
    ) : AuthBlockResult()
}

@Composable
fun SecurityAuthBlock(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        newLevel: SecurityLevel? = null, // required for CHANGE_SECURITY, ignored otherwise
        entryController: EntryController?=null,
        externalCurrentPassphrase: String? = null,
        onExternalCurrentPassphraseChange: ((String) -> Unit)? = null,
        onReady: (AuthBlockResult.Ready) -> Unit,
        onError: (String) -> Unit,
        onCancelled: () -> Unit
) {
    val context = LocalContext.current

	val showCurrent = when (mode) {
        AuthBlockMode.SETUP_NEW -> false
        AuthBlockMode.LOGIN -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.CHANGE_SECURITY -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.CRITICAL_ACTION -> currentLevel == SecurityLevel.HIGH
    }
    val showNew = when (mode) {
        AuthBlockMode.SETUP_NEW -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.LOGIN -> false
        AuthBlockMode.CHANGE_SECURITY -> (newLevel ?: currentLevel) != SecurityLevel.LOW
        AuthBlockMode.CRITICAL_ACTION -> false
    }
    val useCipherBiometric = when (mode) {
        AuthBlockMode.SETUP_NEW, AuthBlockMode.LOGIN, AuthBlockMode.CHANGE_SECURITY -> true
        AuthBlockMode.CRITICAL_ACTION -> currentLevel == SecurityLevel.HIGH
    }

	var internalCurrentPassphrase by remember { mutableStateOf("") }
    val currentPassphrase = externalCurrentPassphrase ?: internalCurrentPassphrase
    val setCurrentPassphrase: (String) -> Unit =
            onExternalCurrentPassphraseChange ?: { internalCurrentPassphrase = it }
    var newPassphrase by remember { mutableStateOf("") }
    var newPassphraseConfirmation by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf(emptyList<String>()) }
    var submitting by remember { mutableStateOf(false) }

    val autoSubmit = mode == AuthBlockMode.CRITICAL_ACTION && !showCurrent && !showNew

    if (autoSubmit && errors.isEmpty()) {
        LaunchedEffect(Unit) { submitting = true }
    }

    if (submitting) {
        Text("Verifying...")
        LaunchedEffect(Unit) {
            try {
                if (showNew) {
                    val validationErrors =
                            PassphraseValidator.validate(newPassphrase, newPassphraseConfirmation)
                    if (validationErrors.isNotEmpty()) {
                        errors = validationErrors
                        submitting = false
                        return@LaunchedEffect
                    }
                }

                val effectiveCurrentPassphrase = if (showCurrent) currentPassphrase else ""

                if (!useCipherBiometric) {
                    // Low/Medium critical action: simple biometric confirmation, no cipher, no
                    // envelope to resolve (DB_KEY already cached in SessionVault).
                    val deferred = BiometricGateChannel.request(null)
                    context.startActivity(
                            Intent(context, BiometricGateActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    when (val outcome = deferred.await()) {
                        is BiometricUnlockOutcome.Success ->
                                onReady(
                                        AuthBlockResult.Ready(
                                                currentPassphrase = effectiveCurrentPassphrase,
                                                newPassphrase = null,
                                                authenticatedCipher = null,
                                                currentInnerWrapped = null,
                                                freshDbKey = null
                                        )
                                )
                        is BiometricUnlockOutcome.Failure -> {
                            errors = listOf(outcome.message)
                            submitting = false
                        }
                        is BiometricUnlockOutcome.Cancelled -> onCancelled()
                    }
                    return@LaunchedEffect
                }

                // Cipher-based path: resolve/unwrap current envelope (SETUP_NEW skips this — no
                // envelope exists yet, encrypt cipher is built directly), then run biometrics.
                val controller =
                        entryController
                                ?: if (mode != AuthBlockMode.SETUP_NEW) {
                                    error("entryController is required for mode=$mode")
                                } else {
                                    null
                                }

                val innerWrapped =
                        if (mode == AuthBlockMode.SETUP_NEW) {
                            null
                        } else {
                            controller!!.resolveInnerWrapped(effectiveCurrentPassphrase)
                        }

                val dbKeyProvider = DbKeyProvider()
                val cipher =
                        if (mode == AuthBlockMode.SETUP_NEW) {
                            dbKeyProvider.ensureFreshWrappingKey()
                            dbKeyProvider.createEncryptCipher()
                        } else {
                            controller!!.buildDecryptCipher(innerWrapped!!.iv)
                        }

                val deferred = BiometricGateChannel.request(cipher)
                context.startActivity(
                        Intent(context, BiometricGateActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )

                when (val outcome = deferred.await()) {
                    is BiometricUnlockOutcome.Success -> {
                        val authenticatedCipher = outcome.authenticatedCipher
                        if (authenticatedCipher == null) {
                            errors = listOf("No authenticated cipher")
                            submitting = false
                        } else {
                            val freshDbKey =
                                    if (mode == AuthBlockMode.CRITICAL_ACTION &&
                                                    innerWrapped != null
                                    ) {
                                        dbKeyProvider.unwrap(authenticatedCipher, innerWrapped)
                                    } else {
                                        null
                                    }
                            onReady(
                                    AuthBlockResult.Ready(
                                            currentPassphrase = effectiveCurrentPassphrase,
                                            newPassphrase = if (showNew) newPassphrase else null,
                                            authenticatedCipher = authenticatedCipher,
                                            currentInnerWrapped = innerWrapped,
                                            freshDbKey = freshDbKey
                                    )
                            )
                        }
                    }
                    is BiometricUnlockOutcome.Failure -> {
                        errors = listOf(outcome.message)
                        submitting = false
                    }
                    is BiometricUnlockOutcome.Cancelled -> onCancelled()
                }
            } catch (e: javax.crypto.AEADBadTagException) {
                errors = listOf("Incorrect passphrase")
                submitting = false
            } catch (e: Exception) {
                errors = listOf(e.message ?: "Unknown error")
                submitting = false
            }
        }
        return
    }

    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
		if (showCurrent) {
            PassphraseField(
                    value = currentPassphrase,
                    onValueChange = setCurrentPassphrase,
                    label = "Current passphrase"
            )
        }
        if (showNew) {
            PassphraseField(value = newPassphrase, onValueChange = { newPassphrase = it })
            PassphraseField(
                    value = newPassphraseConfirmation,
                    onValueChange = { newPassphraseConfirmation = it },
                    label = "Confirm passphrase"
            )
        }

        errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }

        if (!autoSubmit || errors.isNotEmpty()) {
            Button(onClick = { submitting = true }) { Text(if (errors.isNotEmpty()) "Retry" else "Continue") }
        }
    }
}
