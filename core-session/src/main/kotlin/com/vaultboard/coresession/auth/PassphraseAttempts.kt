// core-session/src/main/kotlin/com/vaultboard/coresession/auth/PassphraseAttempts.kt

package com.vaultboard.coresession.auth

/**
 * Passphrases incorrectas desde la última correcta, y cuándo se probó la última, en milisegundos desde que se
 * encendió el teléfono (SystemClock.elapsedRealtime): la hora y los ajustes del sistema se pueden cambiar.
 */
data class PassphraseAttempts internal constructor(val failed: Int, internal val lastElapsed: Long) {

    /**
     * Cuánto falta para poder probar otra. Si el reloj retrocedió, el teléfono se reinició y la espera empieza de
     * nuevo. Un reinicio que no se note porque el reloj ya superó [lastElapsed] solo puede alargarla.
     */
    internal fun waitMs(elapsed: Long): Long {
        if (failed < FREE) return 0
        val wait = WAITS_MS[(failed - FREE).coerceAtMost(WAITS_MS.lastIndex)]
        val waited = if (elapsed < lastElapsed) elapsed else elapsed - lastElapsed
        return (wait - waited).coerceAtLeast(0)
    }

    companion object {
        internal const val FREE = 3
        private val WAITS_MS = longArrayOf(30_000, 60_000, 5 * 60_000, 15 * 60_000)
    }
}

/** Hay que esperar [waitMs] para probar otra passphrase. */
class TooManyAttemptsException(val waitMs: Long) : Exception()
