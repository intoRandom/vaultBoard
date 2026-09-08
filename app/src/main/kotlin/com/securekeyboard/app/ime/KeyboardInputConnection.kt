// app/src/main/kotlin/com/securekeyboard/app/ime/KeyboardInputConnection.kt

package com.securekeyboard.app.ime

/**
 * Abstracts InputConnection for the normal (non-panel) keyboard — testable, no Android import here.
 */
interface KeyboardInputConnection {
    fun commitText(text: String)
    fun deleteBackward()
    fun sendEnter()
}
