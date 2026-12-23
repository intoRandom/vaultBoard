// core-session/src/main/kotlin/com/vaultboard/coresession/ui/SecurityAuthBlock.kt

package com.vaultboard.coresession.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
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
import javax.crypto.Cipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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

/** Antes de pedir nada comprueba el dispositivo ([RiskGate]): ninguna pantalla puede olvidarlo. */
@Composable
fun SecurityAuthBlock(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        /** Solo CHANGE_SECURITY: pedir también una passphrase nueva. */
        askNewPassphrase: Boolean = false,
        entryController: EntryController?=null,
        /** Validación extra de la pantalla al pulsar el botón; false detiene el envío. */
        beforeSubmit: () -> Boolean = { true },
        /** true mientras se procesa (incluido el prompt biométrico). */
        onProcessing: (Boolean) -> Unit = {},
        onReady: (AuthBlockResult.Ready) -> Unit,
        onCancelled: () -> Unit
) {
    RiskGate(mode) {
        AuthForm(
                mode, currentLevel, askNewPassphrase, entryController, beforeSubmit, onProcessing, onReady, onCancelled
        )
    }
}

@Composable
private fun AuthForm(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        askNewPassphrase: Boolean,
        entryController: EntryController?,
        beforeSubmit: () -> Boolean,
        onProcessing: (Boolean) -> Unit,
        onReady: (AuthBlockResult.Ready) -> Unit,
        onCancelled: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current

	val showCurrent = when (mode) {
        AuthBlockMode.SETUP_NEW -> false
        AuthBlockMode.LOGIN -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.CHANGE_SECURITY -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.CRITICAL_ACTION -> currentLevel == SecurityLevel.HIGH
    }
    val showNew = when (mode) {
        AuthBlockMode.SETUP_NEW -> currentLevel != SecurityLevel.LOW
        AuthBlockMode.LOGIN -> false
        AuthBlockMode.CHANGE_SECURITY -> askNewPassphrase
        AuthBlockMode.CRITICAL_ACTION -> false
    }
    val useCipherBiometric = when (mode) {
        AuthBlockMode.SETUP_NEW, AuthBlockMode.LOGIN, AuthBlockMode.CHANGE_SECURITY -> true
        AuthBlockMode.CRITICAL_ACTION -> currentLevel == SecurityLevel.HIGH
    }

    var currentPassphrase by remember { mutableStateOf("") }
    var newPassphrase by remember { mutableStateOf("") }
    var newPassphraseConfirmation by remember { mutableStateOf("") }
    // Fallos que no son de un campo (biometría, Keystore); los de campo van bajo cada input.
    var failure by remember { mutableStateOf<String?>(null) }
    val currentValidation = rememberFieldValidation(currentPassphrase) {
        if (it.isEmpty()) resources.getString(R.string.passphrase_error_required) else null
    }
    val newValidation = rememberFieldValidation(newPassphrase, resources::newPassphraseError)
    val confirmationValidation = rememberFieldValidation(newPassphraseConfirmation) {
        resources.confirmationError(newPassphrase, it)
    }
    // Sin campos que llenar, la biometría se abre directamente. Cambiar la seguridad es la excepción:
    // antes hay que elegir el nivel.
    val autoSubmit = !showCurrent && !showNew &&
            (mode == AuthBlockMode.LOGIN || mode == AuthBlockMode.CRITICAL_ACTION)
    var submitting by remember { mutableStateOf(autoSubmit) }
    val currentOnProcessing by rememberUpdatedState(onProcessing)
    DisposableEffect(submitting) {
        currentOnProcessing(submitting)
        onDispose { if (submitting) currentOnProcessing(false) }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle

    /**
     * El prompt no debe aparecer sobre otra app: si el usuario salió mientras se derivaba la key, se
     * cancela; si iba a abrirse solo (p. ej. el login tras apagar la pantalla), espera a que vuelva.
     */
    suspend fun requestBiometrics(cipher: Cipher?): BiometricUnlockOutcome {
        if (autoSubmit) lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return BiometricUnlockOutcome.Cancelled
        val result = BiometricGateChannel.request(cipher)
        context.startActivity(
                Intent(context, BiometricGateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return result.await()
    }

    if (submitting) {
        LoadingBlock(stringResource(R.string.auth_verifying))
        LaunchedEffect(Unit) {
            try {
                val effectiveCurrentPassphrase = if (showCurrent) currentPassphrase else ""

                if (!useCipherBiometric) {
                    // Low/Medium critical action: simple biometric confirmation, no cipher, no
                    // envelope to resolve (DB_KEY already cached in SessionVault).
                    when (val outcome = requestBiometrics(null)) {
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
                            failure = outcome.message ?: resources.getString(R.string.error_generic)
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

                when (val outcome = requestBiometrics(cipher)) {
                    is BiometricUnlockOutcome.Success -> {
                        val authenticatedCipher = outcome.authenticatedCipher
                        if (authenticatedCipher == null) {
                            failure = resources.getString(R.string.error_generic)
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
                        failure = outcome.message ?: resources.getString(R.string.error_generic)
                        submitting = false
                    }
                    is BiometricUnlockOutcome.Cancelled -> {
                        // Vuelve al formulario: si el caller se queda en esta pantalla (login), el
                        // usuario puede reintentar en vez de quedar atrapado en la carga.
                        submitting = false
                        onCancelled()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: javax.crypto.AEADBadTagException) {
                if (showCurrent) currentValidation.reject(resources.getString(R.string.passphrase_error_incorrect))
                else failure = resources.getString(R.string.error_generic)
                submitting = false
            } catch (e: Exception) {
                failure = resources.getString(e.userMessage())
                submitting = false
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (showCurrent) {
            PassphraseField(
                    value = currentPassphrase,
                    onValueChange = { currentPassphrase = it },
                    label = stringResource(if (showNew) R.string.passphrase_current else R.string.passphrase),
                    error = currentValidation.error
            )
        }
        if (showNew) {
            PassphraseField(
                    value = newPassphrase,
                    onValueChange = { newPassphrase = it },
                    label = stringResource(R.string.passphrase_new),
                    error = newValidation.error,
                    description = stringResource(R.string.passphrase_requirements, PassphraseValidator.MIN_LENGTH)
            )
            PassphraseField(
                    value = newPassphraseConfirmation,
                    onValueChange = { newPassphraseConfirmation = it },
                    label = stringResource(R.string.passphrase_confirm),
                    error = confirmationValidation.error
            )
        }
        failure?.let { ErrorText(it) }
        PrimaryButton(stringResource(if (failure != null) R.string.action_retry else R.string.action_continue), onClick = {
            val shown = buildList {
                if (showCurrent) add(currentValidation)
                if (showNew) {
                    add(newValidation)
                    add(confirmationValidation)
                }
            }
            val screenReady = beforeSubmit()
            if (validateAll(*shown.toTypedArray()) && screenReady) {
                failure = null
                submitting = true
            }
        })
    }
}
