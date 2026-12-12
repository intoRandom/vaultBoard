// core-session/src/main/kotlin/com/securekeyboard/coresession/vault/SessionGuard.kt

package com.securekeyboard.coresession.vault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock

private const val FOREGROUND_TIMEOUT_MS = 2 * 60 * 1000L // Main App / IME panel open
private const val IME_BACKGROUND_TIMEOUT_MS = 5 * 60 * 1000L // IME authenticated, panel closed
private const val REQUEST_CODE = 1001

/**
 * Owns the single inactivity alarm for the whole process. Not exact (doc: "+/- seconds is fine") —
 * uses setAndAllowWhileIdle, avoiding the SCHEDULE_EXACT_ALARM permission entirely.
 *
 * Mode reflects which timeout currently applies; callers switch it explicitly when their context
 * changes (Main App open, IME panel open/closed). resetTimer() re-arms using whatever mode is
 * currently set — this is the single hook SessionVault calls on every successful DB_KEY use.
 */
class SessionGuard(private val context: Context) {

    private enum class Mode { NONE, FOREGROUND, IME_BACKGROUND }

    private var mode: Mode = Mode.NONE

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

    fun enterForegroundContext() {
        mode = Mode.FOREGROUND
        arm(FOREGROUND_TIMEOUT_MS)
    }

    fun enterImeBackgroundContext() {
        mode = Mode.IME_BACKGROUND
        arm(IME_BACKGROUND_TIMEOUT_MS)
    }

    /** Called on every successful DB_KEY use — re-arms using whichever mode is currently active. */
    fun resetTimer() {
        when (mode) {
            Mode.FOREGROUND -> arm(FOREGROUND_TIMEOUT_MS)
            Mode.IME_BACKGROUND -> arm(IME_BACKGROUND_TIMEOUT_MS)
            Mode.NONE -> Unit
        }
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