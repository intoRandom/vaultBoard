// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/SystemClipboardWatcher.kt

package com.securekeyboard.feature.ime.clipboard

import android.content.ClipboardManager
import android.content.Context

class SystemClipboardWatcher(
    context: Context,
    private val history: ClipboardHistory,
    private val onCurrentValueChanged: (String?) -> Unit
) {
    private val clipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private var lastSeenValue: String? = null

    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        val newText = clipboardManager.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.text
            ?.toString()

        lastSeenValue?.let { previous ->
            if (!newText.isNullOrEmpty() && newText != previous) {
                history.pushPrevious(previous)
            }
        }
        if (!newText.isNullOrEmpty()) {
            lastSeenValue = newText
        }
        onCurrentValueChanged(newText)
    }

    fun start() {
    lastSeenValue =
            clipboardManager
                    .primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.text
                    ?.toString()
    onCurrentValueChanged(lastSeenValue)
    clipboardManager.addPrimaryClipChangedListener(listener)
}


    fun stop() {
        clipboardManager.removePrimaryClipChangedListener(listener)
    }
}
