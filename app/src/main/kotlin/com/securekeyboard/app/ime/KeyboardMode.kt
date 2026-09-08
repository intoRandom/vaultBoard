// app/src/main/kotlin/com/securekeyboard/app/ime/KeyboardMode.kt

package com.securekeyboard.app.ime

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
