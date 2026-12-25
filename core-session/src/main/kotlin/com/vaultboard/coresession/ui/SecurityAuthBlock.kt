// core-session/src/main/kotlin/com/vaultboard/coresession/ui/SecurityAuthBlock.kt

package com.vaultboard.coresession.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.corekeystore.BiometricUnlockResult
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.coresession.auth.BiometricGateChannel
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.auth.PassphraseValidator
import com.vaultboard.coresession.auth.TooManyAttemptsException
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.PassphraseField
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.coreui.components.validateAll
import javax.crypto.Cipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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


/**
 * Única regla de cuándo se pide la passphrase actual (definitions.md §5.2). El orden es siempre el mismo:
 * passphrase, si toca, y después biometría.
 */
internal fun asksCurrentPassphrase(mode: AuthBlockMode, level: SecurityLevel, usesPrivateKey: Boolean): Boolean =
        when (mode) {
            AuthBlockMode.SETUP_NEW -> false
            AuthBlockMode.LOGIN, AuthBlockMode.CHANGE_SECURITY -> level != SecurityLevel.LOW
            AuthBlockMode.CRITICAL_ACTION ->
                level == SecurityLevel.HIGH || (level == SecurityLevel.MEDIUM && usesPrivateKey)
        }

sealed class AuthBlockResult {
    data class Ready(
            val currentPassphrase: String,
            val newPassphrase: String?,
            val authenticatedCipher: javax.crypto.Cipher?,
            val currentInnerWrapped: WrappedKeyMaterial?,
            val freshDbKey: ByteArray?,
            /** SessionVault.lockCount al pedir la biometría. */
            val lockCount: Int
    ) : AuthBlockResult()
}

/** Antes de pedir nada comprueba el dispositivo ([RiskGate]): ninguna pantalla puede olvidarlo. */
@Composable
fun SecurityAuthBlock(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        /** Solo CHANGE_SECURITY: pedir también una passphrase nueva. */
        askNewPassphrase: Boolean = false,
        /** Solo CRITICAL_ACTION: la acción abre la clave privada propia, y en Medium eso pide la passphrase. */
        usesPrivateKey: Boolean = false,
        /** Solo LOGIN: explica por qué se bloqueó y no abre la biometría sola, que taparía el texto. */
        lockReason: LockReason? = null,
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
                mode, currentLevel, askNewPassphrase, usesPrivateKey, lockReason, entryController, beforeSubmit, onProcessing, onReady, onCancelled
        )
    }
}

@Composable
private fun AuthForm(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        askNewPassphrase: Boolean,
        usesPrivateKey: Boolean,
        lockReason: LockReason?,
        entryController: EntryController?,
        beforeSubmit: () -> Boolean,
        onProcessing: (Boolean) -> Unit,
        onReady: (AuthBlockResult.Ready) -> Unit,
        onCancelled: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current

    val showCurrent = asksCurrentPassphrase(mode, currentLevel, usesPrivateKey)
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
    // antes hay que elegir el nivel. Tras un bloqueo, primero se lee el motivo.
    val autoSubmit = lockReason == null && !showCurrent && !showNew &&
            (mode == AuthBlockMode.LOGIN || mode == AuthBlockMode.CRITICAL_ACTION)
    var submitting by remember { mutableStateOf(autoSubmit) }
    val currentOnProcessing by rememberUpdatedState(onProcessing)
    DisposableEffect(submitting) {
        currentOnProcessing(submitting)
        onDispose { if (submitting) currentOnProcessing(false) }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sessionVault = context.sessionComponents.sessionVault
    var lockCount by remember { mutableIntStateOf(0) }

    /**
     * El prompt no debe aparecer sobre otra app: si el usuario salió mientras se derivaba la key, se
     * cancela; si iba a abrirse solo (p. ej. el login tras apagar la pantalla), espera a que vuelva.
     */
    suspend fun requestBiometrics(cipher: Cipher?): BiometricUnlockResult {
        if (autoSubmit) lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        else if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return BiometricUnlockResult.Cancelled
        lockCount = sessionVault.lockCount
        return BiometricGateChannel.request(context, cipher)
    }

    if (submitting) {
        LoadingBlock(stringResource(R.string.auth_verifying))
        LaunchedEffect(Unit) {
            try {
                val effectiveCurrentPassphrase = if (showCurrent) currentPassphrase else ""

                // SETUP_NEW aún no tiene envelope; las acciones de Low/Medium no abren nada: la DB_KEY ya
                // está en SessionVault y la biometría solo confirma al dueño.
                val opensEnvelope = useCipherBiometric && mode != AuthBlockMode.SETUP_NEW
                val controller = if (opensEnvelope || showCurrent) {
                    requireNotNull(entryController) { "entryController is required for mode=$mode" }
                } else null
                // Comprueba la passphrase antes de la biometría, en todos los casos en que se pide.
                val resolved = controller?.resolveInnerWrapped(effectiveCurrentPassphrase)
                val innerWrapped = if (opensEnvelope) resolved else null

                val dbKeyProvider = DbKeyProvider()
                val cipher = when {
                    !useCipherBiometric -> null
                    innerWrapped != null -> requireNotNull(controller).buildDecryptCipher(innerWrapped.iv)
                    else -> withContext(Dispatchers.Default) {
                        dbKeyProvider.ensureFreshWrappingKey()
                        dbKeyProvider.createEncryptCipher()
                    }
                }

                when (val outcome = requestBiometrics(cipher)) {
                    is BiometricUnlockResult.Success -> {
                        val authenticatedCipher = outcome.authenticatedCipher
                        val freshDbKey =
                                if (mode == AuthBlockMode.CRITICAL_ACTION && innerWrapped != null) {
                                    withContext(Dispatchers.Default) {
                                        dbKeyProvider.unwrap(requireNotNull(authenticatedCipher), innerWrapped)
                                    }
                                } else {
                                    null
                                }
                        // Se bloqueó tras aceptar la huella: hay que volver a autenticarse.
                        if (lockCount != sessionVault.lockCount) {
                            freshDbKey?.fill(0)
                            submitting = false
                            return@LaunchedEffect
                        }
                        onReady(
                                AuthBlockResult.Ready(
                                        currentPassphrase = effectiveCurrentPassphrase,
                                        newPassphrase = if (showNew) newPassphrase else null,
                                        authenticatedCipher = authenticatedCipher,
                                        currentInnerWrapped = innerWrapped,
                                        freshDbKey = freshDbKey,
                                        lockCount = lockCount
                                )
                        )
                    }
                    is BiometricUnlockResult.Failure -> {
                        failure = outcome.message ?: resources.getString(R.string.error_generic)
                        submitting = false
                    }
                    is BiometricUnlockResult.Cancelled -> {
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
            } catch (e: TooManyAttemptsException) {
                submitting = false // el formulario muestra cuánto falta
            } catch (e: Exception) {
                failure = resources.getString(e.userMessage())
                submitting = false
            }
        }
        return
    }

    // Se relee cada segundo para la cuenta atrás.
    val attempts by produceState(0 to 0L, entryController) {
        while (showCurrent && entryController != null) {
            value = entryController.passphraseAttempts()
            delay(1_000)
        }
    }
    val (failedAttempts, waitMs) = attempts

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        lockReason?.let { DescriptionText(stringResource(it.message)) }
        if (showCurrent) {
            PassphraseField(
                    value = currentPassphrase,
                    onValueChange = { currentPassphrase = it },
                    label = stringResource(if (showNew) R.string.passphrase_current else R.string.passphrase),
                    error = currentValidation.error
            )
            // Avisa al dueño de los intentos que no hizo.
            if (failedAttempts > 0) {
                DescriptionText(pluralStringResource(R.plurals.passphrase_failed_attempts, failedAttempts, failedAttempts))
            }
            if (waitMs > 0) ErrorText(stringResource(R.string.passphrase_wait, resources.waitText(waitMs)))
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
        PrimaryButton(stringResource(if (failure != null) R.string.action_retry else R.string.action_continue), enabled = waitMs == 0L, onClick = {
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
