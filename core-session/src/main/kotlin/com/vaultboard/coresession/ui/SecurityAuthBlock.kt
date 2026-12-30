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
 * "every required block is always shown, with no steps"). All applicable fields render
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
 * The only rule for when the current passphrase is requested (definitions.md §5.2). The order is always the
 * same: passphrase, if required, and then biometrics.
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
            /** SessionVault.lockCount when biometrics was requested. */
            val lockCount: Int
    ) : AuthBlockResult()
}

/** Before asking for anything it checks the device ([RiskGate]): no screen can forget to. */
@Composable
fun SecurityAuthBlock(
        mode: AuthBlockMode,
        currentLevel: SecurityLevel,
        /** CHANGE_SECURITY only: also ask for a new passphrase. */
        askNewPassphrase: Boolean = false,
        /** CRITICAL_ACTION only: the action opens the user's own private key, and in Medium that requires the passphrase. */
        usesPrivateKey: Boolean = false,
        /** LOGIN only: explains why it was locked and does not open biometrics by itself, which would cover the text. */
        lockReason: LockReason? = null,
        entryController: EntryController?=null,
        /** Extra validation by the screen when the button is pressed; false stops the submission. */
        beforeSubmit: () -> Boolean = { true },
        /** true while processing (including the biometric prompt). */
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
    // Failures that don't belong to a field (biometrics, Keystore); field errors go under each input.
    var failure by remember { mutableStateOf<String?>(null) }
    val currentValidation = rememberFieldValidation(currentPassphrase) {
        if (it.isEmpty()) resources.getString(R.string.passphrase_error_required) else null
    }
    val newValidation = rememberFieldValidation(newPassphrase, resources::newPassphraseError)
    val confirmationValidation = rememberFieldValidation(newPassphraseConfirmation) {
        resources.confirmationError(newPassphrase, it)
    }
    // With no fields to fill in, biometrics opens directly. Changing security is the exception:
    // the level must be chosen first. After a lock, the reason is read first.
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
     * The prompt must not appear over another app: if the user left while the key was being derived, it is
     * cancelled; if it was going to open by itself (e.g. login after the screen turned off), it waits for them.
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

                // SETUP_NEW has no envelope yet; Low/Medium actions open nothing: the DB_KEY is already
                // in SessionVault and biometrics only confirms the owner.
                val opensEnvelope = useCipherBiometric && mode != AuthBlockMode.SETUP_NEW
                val controller = if (opensEnvelope || showCurrent) {
                    requireNotNull(entryController) { "entryController is required for mode=$mode" }
                } else null
                // Checks the passphrase before biometrics, in every case where it is requested.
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
                        // It was locked after the fingerprint was accepted: authentication is needed again.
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
                        // Returns to the form: if the caller stays on this screen (login), the
                        // user can retry instead of being stuck on loading.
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
                submitting = false // the form shows how long is left
            } catch (e: Exception) {
                failure = resources.getString(e.userMessage())
                submitting = false
            }
        }
        return
    }

    // Read again every second for the countdown.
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
            // Tells the owner about attempts they did not make.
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
