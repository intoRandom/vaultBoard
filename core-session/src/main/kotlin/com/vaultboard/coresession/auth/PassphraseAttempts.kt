// core-session/src/main/kotlin/com/vaultboard/coresession/auth/PassphraseAttempts.kt

package com.vaultboard.coresession.auth

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Reloj que no depende de la hora del teléfono, que cualquiera puede cambiar. */
internal data class BootClock(val boot: Int, val elapsed: Long) {
    companion object {
        fun now(context: Context) = BootClock(
            boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
            elapsed = SystemClock.elapsedRealtime()
        )
    }
}

/** Passphrases incorrectas desde la última correcta, y cuándo se probó la última. */
data class PassphraseAttempts internal constructor(val failed: Int, internal val last: BootClock) {

    /** Cuánto falta para poder probar otra. Tras reiniciar el teléfono, la espera empieza de nuevo. */
    internal fun waitMs(now: BootClock): Long {
        if (failed < FREE) return 0
        val wait = WAITS_MS[(failed - FREE).coerceAtMost(WAITS_MS.lastIndex)]
        val rebooted = now.boot != last.boot || now.elapsed < last.elapsed
        val waited = if (rebooted) now.elapsed else now.elapsed - last.elapsed
        return (wait - waited).coerceAtLeast(0)
    }

    companion object {
        internal const val FREE = 3
        private val WAITS_MS = longArrayOf(30_000, 60_000, 5 * 60_000, 15 * 60_000)
    }
}

/** Hay que esperar [waitMs] para probar otra passphrase. */
class TooManyAttemptsException(val waitMs: Long) : Exception()
