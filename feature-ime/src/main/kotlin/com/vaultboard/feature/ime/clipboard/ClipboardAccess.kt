// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/clipboard/ClipboardAccess.kt

package com.vaultboard.feature.ime.clipboard

interface ClipboardAccess {
    fun read(): String?
    fun write(text: String)
    fun clear()
}
