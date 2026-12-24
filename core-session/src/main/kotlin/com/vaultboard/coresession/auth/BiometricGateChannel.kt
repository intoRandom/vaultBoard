// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricGateChannel.kt

package com.vaultboard.coresession.auth

import android.content.Context
import com.vaultboard.corekeystore.BiometricUnlockResult
import com.vaultboard.coresession.lifecycle.LockException
import com.vaultboard.coresession.lifecycle.LockExceptionState
import javax.crypto.Cipher
import kotlinx.coroutines.CompletableDeferred

/**
 * In-process handoff between whoever requests a biometric gate (IME, via trampoline; Main,
 * directly) and BiometricGateActivity. Same package/process (doc: single process) — a Cipher can't
 * safely cross an Intent, so it's passed in memory instead.
 *
 * Single pending request at a time: a new request overwrites any unresolved previous one.
 */
internal object BiometricGateChannel {

    private var pendingCipher: Cipher? = null
    private var pendingResult: CompletableDeferred<BiometricUnlockResult>? = null

    private var ticket: LockExceptionState.Ticket? = null

    /** Tapar la pantalla con el aviso no cuenta como salir de la app, durante un tiempo limitado. */
    fun request(context: Context, cipher: Cipher?): CompletableDeferred<BiometricUnlockResult> {
        val deferred = CompletableDeferred<BiometricUnlockResult>()
        pendingCipher = cipher
        pendingResult = deferred
        ticket = LockException.begin(context, LockException.Reason.BIOMETRICS)
        return deferred
    }

    fun takeCipher(): Cipher? = pendingCipher

    /** Si ya se bloqueó, una huella que llega tarde no abre nada. */
    fun resolve(outcome: BiometricUnlockResult) {
        val onTime = ticket?.let(LockException::finish) ?: false
        pendingResult?.complete(if (onTime) outcome else BiometricUnlockResult.Cancelled)
        pendingCipher = null
        pendingResult = null
        ticket = null
    }
}
