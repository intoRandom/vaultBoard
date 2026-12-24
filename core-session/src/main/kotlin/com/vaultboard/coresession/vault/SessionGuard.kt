// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionGuard.kt

package com.vaultboard.coresession.vault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

private const val REQUEST_CODE = 1001

/**
 * Owns the single inactivity alarm for the whole process. Not exact (doc: "+/- seconds is fine") —
 * uses setAndAllowWhileIdle, avoiding the SCHEDULE_EXACT_ALARM permission entirely.
 *
 * Mode reflects which timeout currently applies; callers switch it explicitly when their context
 * changes (Main App open, IME panel open/closed). resetTimer() re-arms using whatever mode is
 * currently set — this is the single hook SessionVault calls on every successful DB_KEY use.
 */
class SessionGuard(private val context: Context, private val times: LockTimes) {

    private enum class Mode(val time: LockTime?) {
        NONE(null), FOREGROUND(LockTime.INACTIVITY), IME_BACKGROUND(LockTime.KEYBOARD_SESSION)
    }

    private var mode: Mode = Mode.NONE
    private var paused = false

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, SessionTimeoutReceiver::class.java)
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun enterForegroundContext() = enter(Mode.FOREGROUND)

    fun enterImeBackgroundContext() = enter(Mode.IME_BACKGROUND)

    private fun enter(newMode: Mode) {
        mode = newMode
        resetTimer()
    }

    /** Called on every successful DB_KEY use — re-arms using whichever mode is currently active. */
    fun resetTimer() {
        if (paused) return
        mode.time?.let { arm(times.valueOf(it)) }
    }

    /** Mientras dura una LockException cuenta el límite de esta; al terminar, el plazo empieza de cero. */
    internal fun pause() {
        paused = true
        alarmManager.cancel(pendingIntent)
    }

    internal fun resume() {
        paused = false
        resetTimer()
    }

    fun cancel() {
        mode = Mode.NONE
        alarmManager.cancel(pendingIntent)
    }

    private fun arm(timeoutMs: Long) {
        val triggerAt = SystemClock.elapsedRealtime() + timeoutMs
        alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
    }
}
