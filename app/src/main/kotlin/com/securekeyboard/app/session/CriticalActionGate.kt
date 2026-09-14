// app/src/main/kotlin/com/securekeyboard/app/session/CriticalActionGate.kt

package com.securekeyboard.app.session

import android.content.Context
import android.content.Intent
import com.securekeyboard.corestorage.AuthenticatedStorageAccess
import com.securekeyboard.corestorage.PassphraseEnvelope

/**
 * Shared gate for critical (DB-touching) actions, used identically by Main App and IME. Low/Medium:
 * biometrics only confirm device ownership — DB_KEY is already cached, nothing is re-derived. High:
 * passphrase is required because DB_KEY is never cached; this derives a fresh single-use key.
 *
 * Goes through the same BiometricGateChannel/BiometricGateActivity trampoline as every other
 * biometric prompt in the app (doc: single process) — never talks to BiometricPrompt directly, so
 * it doesn't need a FragmentActivity of its own; any Context that can start an Activity works.
 */
sealed class CriticalActionResult {
    object Authorized : CriticalActionResult()
    data class AuthorizedWithFreshKey(val dbKey: ByteArray) : CriticalActionResult()
    data class Denied(val message: String) : CriticalActionResult()
    object Cancelled : CriticalActionResult()
}

class CriticalActionGate(
        private val storageAccess: AuthenticatedStorageAccess = AuthenticatedStorageAccess()
) {

    suspend fun authorizeLowOrMedium(context: Context): CriticalActionResult {
        val deferred = BiometricGateChannel.request(null)
        context.startActivity(
                Intent(context, BiometricGateActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        return when (val outcome = deferred.await()) {
            is BiometricUnlockOutcome.Success -> CriticalActionResult.Authorized
            is BiometricUnlockOutcome.Cancelled -> CriticalActionResult.Cancelled
            is BiometricUnlockOutcome.Failure -> CriticalActionResult.Denied(outcome.message)
        }
    }

    fun authorizeHigh(
            authenticatedCipher: javax.crypto.Cipher,
            passphraseEnvelope: PassphraseEnvelope,
            passphrase: String
    ): CriticalActionResult {
        val freshKey = storageAccess.unlockDbKey(authenticatedCipher, passphraseEnvelope, passphrase)
        return CriticalActionResult.AuthorizedWithFreshKey(freshKey)
    }
}