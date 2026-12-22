// core-session/src/main/kotlin/com/vaultboard/coresession/ui/SecurityAuthBlock.kt

package com.vaultboard.coresession.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.coresession.auth.BiometricGateActivity
import com.vaultboard.coresession.auth.BiometricGateChannel
import com.vaultboard.coresession.auth.BiometricUnlockOutcome
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.auth.PassphraseValidator
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.PassphraseField
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.coreui.components.validateAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single, mode-driven auth block reused across setup, security changes, and critical actions (doc:
 * "siempre se muestran todos los bloques que se requiera, sin pasos"). All applicable fields render
 * at once; a single button validates every visible field and then runs, in order: resolve current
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
    // Fallos que no son de un campo (biometría, Keystore); los de campo van bajo cada input.
    var failure by remember { mutableStateOf<String?>(null) }
    val currentValidation = rememberFieldValidation(currentPassphrase) {
        if (it.isEmpty()) "Enter your passphrase" else null
    }
    val newValidation = rememberFieldValidation(newPassphrase, PassphraseValidator::validateNew)
    val confirmationValidation = rememberFieldValidation(newPassphraseConfirmation) {
        PassphraseValidator.validateConfirmation(newPassphrase, it)
    }
    var submitting by remember { mutableStateOf(false) }

    val autoSubmit = mode == AuthBlockMode.CRITICAL_ACTION && !showCurrent && !showNew

    if (autoSubmit && failure == null) {
        LaunchedEffect(Unit) { submitting = true }
    }

    if (submitting) {
        LoadingBlock("Verifying...")
        LaunchedEffect(Unit) {
            try {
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
                            failure = outcome.message
                            submitting = false
                        }
                        is BiometricUnlockOutcome.Cancelled -> {
                            submitting = false
                            onCancelled()
                        }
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
                            withContext(Dispatchers.Default) {
                                dbKeyProvider.ensureFreshWrappingKey()
                                dbKeyProvider.createEncryptCipher()
                            }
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
                            failure = "No authenticated cipher"
                            submitting = false
                        } else {
                            val freshDbKey =
                                    if (mode == AuthBlockMode.CRITICAL_ACTION &&
                                                    innerWrapped != null
                                    ) {
                                        withContext(Dispatchers.Default) {
                                            dbKeyProvider.unwrap(authenticatedCipher, innerWrapped)
                                        }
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
                        failure = outcome.message
                        submitting = false
                    }
                    is BiometricUnlockOutcome.Cancelled -> {
                        // Vuelve al formulario: si el caller se queda en esta pantalla (login), el
                        // usuario puede reintentar en vez de quedar atrapado en "Verifying...".
                        submitting = false
                        onCancelled()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: javax.crypto.AEADBadTagException) {
                if (showCurrent) currentValidation.reject("Incorrect passphrase") else failure = "Incorrect passphrase"
                submitting = false
            } catch (e: Exception) {
                failure = e.message ?: "Unknown error"
                submitting = false
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (showCurrent) {
            PassphraseField(
                    value = currentPassphrase,
                    onValueChange = setCurrentPassphrase,
                    label = if (showNew) "Current passphrase" else "Passphrase",
                    error = currentValidation.error
            )
        }
        if (showNew) {
            PassphraseField(
                    value = newPassphrase,
                    onValueChange = { newPassphrase = it },
                    label = "New passphrase",
                    error = newValidation.error,
                    description = PassphraseValidator.REQUIREMENTS
            )
            PassphraseField(
                    value = newPassphraseConfirmation,
                    onValueChange = { newPassphraseConfirmation = it },
                    label = "Confirm passphrase",
                    error = confirmationValidation.error
            )
        }
        failure?.let { ErrorText(it) }
        if (!autoSubmit || failure != null) {
            PrimaryButton(if (failure != null) "Retry" else "Continue", onClick = {
                val shown = buildList {
                    if (showCurrent) add(currentValidation)
                    if (showNew) {
                        add(newValidation)
                        add(confirmationValidation)
                    }
                }
                if (validateAll(*shown.toTypedArray())) {
                    failure = null
                    submitting = true
                }
            })
        }
    }
}
