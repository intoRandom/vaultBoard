// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionGuard.kt

package com.vaultboard.coresession.vault

/** Notifies when the deadline arrives, on the elapsedRealtime clock. Only one is active. */
internal interface TimeoutAlarm {
    fun schedule(deadline: Long, onTime: () -> Unit)
    fun cancel()
}

/**
 * The session's inactivity time, one per process (docs/design.md §5.7). Pure logic; the waiting is done by
 * [TimeoutAlarm]. The deadline is stored and compared with the clock before renewing it: even if the notice
 * arrives late, an expired session is never renewed.
 *
 * The mode says which time applies; it is changed by whoever is on screen. Use on the main thread only.
 */
class SessionGuard internal constructor(
    private val timeOf: (LockTime) -> Long,
    private val alarm: TimeoutAlarm,
    private val now: () -> Long
) {

    private enum class Mode(val time: LockTime?) {
        NONE(null), FOREGROUND(LockTime.INACTIVITY), IME_BACKGROUND(LockTime.KEYBOARD_SESSION)
    }

    private var mode: Mode = Mode.NONE
    private var paused = false
    private var deadline: Long? = null

    /** Set by [SessionVault]: locks. */
    internal var onExpired: () -> Unit = {}

    fun enterForegroundContext() = enter(Mode.FOREGROUND)

    fun enterImeBackgroundContext() = enter(Mode.IME_BACKGROUND)

    private fun enter(newMode: Mode) {
        expireIfDue()
        mode = newMode
        arm()
    }

    /** There was activity: the period starts over, unless it had already expired. */
    fun resetTimer() {
        if (!expireIfDue()) arm()
    }

    /** Locks if the deadline has passed. */
    fun expireIfDue(): Boolean {
        if (now() < (deadline ?: return false)) return false
        deadline = null
        onExpired()
        return true
    }

    /** While a LockException lasts, its limit counts; when it ends, the period starts from zero. */
    internal fun pause() {
        expireIfDue()
        paused = true
        disarm()
    }

    internal fun resume() {
        paused = false
        arm()
    }

    fun cancel() {
        mode = Mode.NONE
        disarm()
    }

    private fun arm() {
        val time = mode.time
        if (paused || time == null) return
        val newDeadline = now() + timeOf(time)
        deadline = newDeadline
        alarm.schedule(newDeadline) { expireIfDue() }
    }

    private fun disarm() {
        deadline = null
        alarm.cancel()
    }
}
