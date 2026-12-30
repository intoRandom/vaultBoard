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

    /** The prompt's own text, instead of the general one. */
    class Text(val title: String, val description: String)

    class Request(val cipher: Cipher?, val text: Text?)

    private var pendingRequest: Request? = null
    private var pendingResult: CompletableDeferred<BiometricUnlockResult>? = null

    private var ticket: LockExceptionState.Ticket? = null

    /**
     * Shows the prompt and waits for the answer. Covering the screen with it does not count as leaving the
     * app, for a limited time.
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

    /** If it was already locked, a fingerprint that arrives late opens nothing. */
    fun resolve(outcome: BiometricUnlockResult) {
        val onTime = ticket?.let(LockException::finish) ?: false
        pendingResult?.complete(if (onTime) outcome else BiometricUnlockResult.Cancelled)
        pendingRequest = null
        pendingResult = null
        ticket = null
    }
}
