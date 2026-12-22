// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/SystemClipboardAccess.kt

package com.vaultboard.feature.cryptopanel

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
        clipboardManager.setPrimaryClip(ClipData.newPlainText("vaultboard", text))
    }

    override fun clear() {
        clipboardManager.clearPrimaryClip()
    }
}