// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricGateChannel.kt

package com.vaultboard.coresession.auth

import javax.crypto.Cipher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * In-process handoff between whoever requests a biometric gate (IME, via trampoline; Main,
 * directly) and BiometricGateActivity. Same package/process (doc: single process) — a Cipher can't
 * safely cross an Intent, so it's passed in memory instead.
 *
 * Single pending request at a time: a new request overwrites any unresolved previous one.
 */
object BiometricGateChannel {

    private var pendingCipher: Cipher? = null
    private var pendingResult: CompletableDeferred<BiometricUnlockOutcome>? = null

    private val _inFlight = MutableStateFlow(false)

    /** Hay un prompt pedido y sin respuesta: tapar la pantalla no cuenta como salir de la app. */
    val inFlight: StateFlow<Boolean> = _inFlight

    fun request(cipher: Cipher?): CompletableDeferred<BiometricUnlockOutcome> {
        val deferred = CompletableDeferred<BiometricUnlockOutcome>()
        pendingCipher = cipher
        pendingResult = deferred
        _inFlight.value = true
        return deferred
    }

    fun takeCipher(): Cipher? = pendingCipher

    fun resolve(outcome: BiometricUnlockOutcome) {
        pendingResult?.complete(outcome)
        pendingCipher = null
        pendingResult = null
        _inFlight.value = false
    }
}

sealed class BiometricUnlockOutcome {
    data class Success(val authenticatedCipher: Cipher?) : BiometricUnlockOutcome()
    data class Failure(val message: String?) : BiometricUnlockOutcome()
    object Cancelled : BiometricUnlockOutcome()
}
