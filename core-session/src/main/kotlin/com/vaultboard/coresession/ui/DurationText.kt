// core-session/src/main/kotlin/com/vaultboard/coresession/ui/DurationText.kt

package com.vaultboard.coresession.ui

import android.content.res.Resources
import com.vaultboard.corei18n.R

/** "30 seconds", "1 minute"… */
fun Resources.durationText(ms: Long): String {
    val seconds = (ms / 1_000).toInt()
    return if (seconds % 60 == 0) getQuantityString(R.plurals.duration_minutes, seconds / 60, seconds / 60)
    else getQuantityString(R.plurals.duration_seconds, seconds, seconds)
}
