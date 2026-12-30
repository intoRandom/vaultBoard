// core-session/src/main/kotlin/com/vaultboard/coresession/auth/PassphraseAttempts.kt

package com.vaultboard.coresession.auth

/**
 * Incorrect passphrases since the last correct one, and when the last one was tried, in milliseconds since the
 * phone was turned on (SystemClock.elapsedRealtime): the system's time and settings can be changed.
 */
data class PassphraseAttempts internal constructor(val failed: Int, internal val lastElapsed: Long) {

    /**
     * How long until another one can be tried. If the clock went backwards, the phone was restarted and the wait
     * starts over. A restart that goes unnoticed because the clock already passed [lastElapsed] can only extend it.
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

/** [waitMs] must pass before trying another passphrase. */
class TooManyAttemptsException(val waitMs: Long) : Exception()
