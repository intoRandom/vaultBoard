// app/src/main/kotlin/com/securekeyboard/app/panel/ClipboardAccess.kt

package com.securekeyboard.app.panel

interface ClipboardAccess {
    fun read(): String?
    fun write(text: String)
    fun clear()
}
