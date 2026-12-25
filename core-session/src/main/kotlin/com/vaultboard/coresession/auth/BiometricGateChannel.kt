// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricGateChannel.kt

package com.vaultboard.coresession.auth

import android.content.Context
import android.content.Intent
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

    /** Texto propio del aviso, en lugar del general. */
    class Text(val title: String, val description: String)

    class Request(val cipher: Cipher?, val text: Text?)

    private var pendingRequest: Request? = null
    private var pendingResult: CompletableDeferred<BiometricUnlockResult>? = null

    private var ticket: LockExceptionState.Ticket? = null

    /**
     * Muestra el aviso y espera la respuesta. Tapar la pantalla con él no cuenta como salir de la app,
     * durante un tiempo limitado.
     */
    suspend fun request(context: Context, cipher: Cipher?, text: Text? = null): BiometricUnlockResult {
        val deferred = CompletableDeferred<BiometricUnlockResult>()
        pendingRequest = Request(cipher, text)
        pendingResult = deferred
        ticket = LockException.begin(context, LockException.Reason.BIOMETRICS)
        context.startActivity(
            Intent(context, BiometricGateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return deferred.await()
    }

    fun currentRequest(): Request? = pendingRequest

    /** Si ya se bloqueó, una huella que llega tarde no abre nada. */
    fun resolve(outcome: BiometricUnlockResult) {
        val onTime = ticket?.let(LockException::finish) ?: false
        pendingResult?.complete(if (onTime) outcome else BiometricUnlockResult.Cancelled)
        pendingRequest = null
        pendingResult = null
        ticket = null
    }
}
