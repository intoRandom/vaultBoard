// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/ClipboardHistory.kt

package com.securekeyboard.feature.ime.clipboard

import androidx.compose.runtime.mutableStateListOf

private const val HISTORY_LIMIT = 4

/** Observable so Compose recomposes ClipboardPanelView live as new copies arrive. */
class ClipboardHistory {

    val entries = mutableStateListOf<String>()

    fun pushPrevious(previousValue: String) {
        if (entries.size >= HISTORY_LIMIT) {
            entries.removeAt(entries.lastIndex)
        }
        entries.add(0, previousValue)
    }
}
