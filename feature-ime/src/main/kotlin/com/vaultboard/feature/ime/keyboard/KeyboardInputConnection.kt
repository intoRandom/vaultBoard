// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/keyboard/KeyboardInputConnection.kt

package com.vaultboard.feature.ime.keyboard

/**
 * Abstracts InputConnection for the normal (non-panel) keyboard — testable, no Android import here.
 */
interface KeyboardInputConnection {
    fun commitText(text: String)
    fun deleteBackward()
    fun sendEnter()
}
