// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/keyboard/KeyboardInputConnection.kt

package com.securekeyboard.feature.ime.keyboard

/**
 * Abstracts InputConnection for the normal (non-panel) keyboard — testable, no Android import here.
 */
interface KeyboardInputConnection {
    fun commitText(text: String)
    fun deleteBackward()
    fun sendEnter()
}
