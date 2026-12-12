// core-session/src/main/kotlin/com/securekeyboard/coresession/auth/BiometricGateChannel.kt

package com.securekeyboard.coresession.auth

import javax.crypto.Cipher
import kotlinx.coroutines.CompletableDeferred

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

    fun request(cipher: Cipher?): CompletableDeferred<BiometricUnlockOutcome> {
        val deferred = CompletableDeferred<BiometricUnlockOutcome>()
        pendingCipher = cipher
        pendingResult = deferred
        return deferred
    }

    fun takeCipher(): Cipher? = pendingCipher

    fun resolve(outcome: BiometricUnlockOutcome) {
        pendingResult?.complete(outcome)
        pendingCipher = null
        pendingResult = null
    }
}

sealed class BiometricUnlockOutcome {
    data class Success(val authenticatedCipher: Cipher?) : BiometricUnlockOutcome()
    data class Failure(val message: String) : BiometricUnlockOutcome()
    object Cancelled : BiometricUnlockOutcome()
}
