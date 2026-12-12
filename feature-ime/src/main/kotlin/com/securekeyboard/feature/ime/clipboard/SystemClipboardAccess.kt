// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/SystemClipboardAccess.kt

package com.securekeyboard.feature.ime.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/**
 * Lectura fresca directa del clipboard del sistema (doc: "lectura fresca cada vez que se abre
 * crypto panel"), independiente del caché de SystemClipboardWatcher — ese watcher sirve al
 * clipboard propio con historial; esto es solo para el panel crypto.
 */
class SystemClipboardAccess(context: Context) : ClipboardAccess {

    private val clipboardManager =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    override fun read(): String? =
            clipboardManager.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.text
                    ?.toString()

    override fun write(text: String) {
        clipboardManager.setPrimaryClip(ClipData.newPlainText("secure_keyboard", text))
    }

    override fun clear() {
        clipboardManager.clearPrimaryClip()
    }
}