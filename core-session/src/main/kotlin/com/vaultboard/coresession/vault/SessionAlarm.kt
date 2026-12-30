// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionAlarm.kt

package com.vaultboard.coresession.vault

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REQUEST_CODE = 1001

/**
 * Two notices for the same time: our own, punctual while the phone is awake, and a system alarm in case it
 * is suspended. The alarm may arrive minutes late (the exact alarm permission is not requested).
 */
internal class SessionAlarm(private val context: Context) : TimeoutAlarm {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val scope = MainScope()
    private var waiting: Job? = null

    private val pendingIntent: PendingIntent by lazy {
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, SessionTimeoutReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun schedule(deadline: Long, onTime: () -> Unit) {
        alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pendingIntent)
        waiting?.cancel()
        waiting = scope.launch {
            while (true) {
                val left = deadline - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(left)
            }
            onTime()
        }
    }

    override fun cancel() {
        alarmManager.cancel(pendingIntent)
        waiting?.cancel()
        waiting = null
    }
}
