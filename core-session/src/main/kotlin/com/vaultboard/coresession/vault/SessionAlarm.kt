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
 * Dos avisos para la misma hora: uno propio, puntual mientras el teléfono está despierto, y una alarma del
 * sistema por si se suspende. La alarma puede llegar minutos tarde (no se pide permiso de alarmas exactas).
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
