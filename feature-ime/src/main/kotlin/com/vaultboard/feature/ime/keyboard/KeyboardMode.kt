// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/keyboard/KeyboardMode.kt

package com.vaultboard.feature.ime.keyboard

enum class KeyboardMode {
    LETTERS,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMBERS
}

data class KeyboardState(
        val mode: KeyboardMode = KeyboardMode.LETTERS,
        val isShiftActive: Boolean = false
)
