// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/SystemClipboardAccess.kt

package com.vaultboard.feature.cryptopanel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/**
 * Fresh, direct read of the system clipboard (doc: "a fresh read every time the crypto panel is
 * opened"), independent of SystemClipboardWatcher's cache — that watcher serves the keyboard's own
 * clipboard with history; this is only for the crypto panel.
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