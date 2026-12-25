// core-session/src/main/kotlin/com/vaultboard/coresession/ui/DurationText.kt

package com.vaultboard.coresession.ui

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.vaultboard.corei18n.R

/** "30 seconds", "1 minute", "24 hours"… en la unidad más grande que dé un número entero. */
fun Resources.durationText(ms: Long): String {
    fun text(@PluralsRes unit: Int, amount: Long) = getQuantityString(unit, amount.toInt(), amount.toInt())
    val seconds = ms / 1_000
    return when {
        seconds % 60 != 0L -> text(R.plurals.duration_seconds, seconds)
        seconds % 3_600 != 0L -> text(R.plurals.duration_minutes, seconds / 60)
        seconds % 86_400 != 0L || seconds == 86_400L -> text(R.plurals.duration_hours, seconds / 3_600)
        else -> text(R.plurals.duration_days, seconds / 86_400)
    }
}

/** Tiempo que falta, redondeado hacia arriba: en segundos el último minuto y en minutos antes. */
internal fun Resources.waitText(ms: Long): String {
    val unit = if (ms > 60_000) 60_000 else 1_000
    return durationText((ms + unit - 1) / unit * unit)
}

/** Fecha y hora cortas, con el formato del teléfono. */
@Composable
fun dateTimeText(time: Long): String = DateUtils.formatDateTime(
    LocalContext.current, time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
)
