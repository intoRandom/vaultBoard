// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/ClipboardAccess.kt

package com.vaultboard.feature.cryptopanel

interface ClipboardAccess {
    fun read(): String?
    fun write(text: String)
    fun clear()
}
