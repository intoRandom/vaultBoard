// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/SystemClipboardWatcher.kt

package com.securekeyboard.feature.ime.clipboard

import android.content.ClipboardManager
import android.content.Context

/**
 * Observa el clipboard del sistema SOLO mientras el teclado está visible (definitions.md §2: sin
 * listener persistente). start()/stop() son idempotentes y los llama el Service en
 * onStartInputView / onFinishInputView.
 *
 * Lo copiado mientras el teclado estaba oculto no se observa: al reabrir solo se compara el valor
 * actual con el último visto, y si cambió, el anterior pasa al historial.
 */
class SystemClipboardWatcher(
    context: Context,
    private val history: ClipboardHistory,
    private val onCurrentValueChanged: (String?) -> Unit
) {
    private val clipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private var lastSeenValue: String? = null
    private var listening = false

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { onClipboardValue(readCurrent()) }

    fun start() {
        onClipboardValue(readCurrent())
        if (!listening) {
            clipboardManager.addPrimaryClipChangedListener(listener)
            listening = true
        }
    }

    fun stop() {
        if (listening) {
            clipboardManager.removePrimaryClipChangedListener(listener)
            listening = false
        }
    }

    private fun onClipboardValue(newText: String?) {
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

    private fun readCurrent(): String? =
        clipboardManager.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.text
            ?.toString()
}
