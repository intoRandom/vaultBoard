// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/ClipboardAccess.kt

package com.securekeyboard.feature.ime.clipboard

interface ClipboardAccess {
    fun read(): String?
    fun write(text: String)
    fun clear()
}
