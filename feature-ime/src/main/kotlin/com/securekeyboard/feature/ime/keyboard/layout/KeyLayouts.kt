// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/keyboard/layout/KeyLayouts.kt

package com.securekeyboard.feature.ime.keyboard.layout

/**
 * Static key sets per mode (doc-agreed layout). Letters get upper/lowercase resolved at render time
 * via isShiftActive.
 */
object KeyLayouts {

    val LETTERS_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    val LETTERS_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    val LETTERS_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

    val SYMBOLS_1_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    val SYMBOLS_1_ROW_2 = listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/")
    val SYMBOLS_1_ROW_3 = listOf("*", "\"", "'", ":", ";", "!", "?")

    val SYMBOLS_2_ROW_1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "∆")
    val SYMBOLS_2_ROW_2 = listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\")
    val SYMBOLS_2_ROW_3 = listOf("%", "©", "®", "™", "✓", "[", "]")

}
