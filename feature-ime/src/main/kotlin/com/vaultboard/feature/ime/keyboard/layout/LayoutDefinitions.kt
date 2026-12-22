// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/keyboard/layout/LayoutDefinitions.kt

package com.vaultboard.feature.ime.keyboard.layout

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.ui.unit.dp
import com.vaultboard.corei18n.R
import com.vaultboard.feature.ime.keyboard.KeyboardMode

// --- Archivo de Configuración de Layouts ---
internal object LayoutDefinitions {

    /**
     * Letters need shift-aware behavior: the label shown depends on live
     * shift state (read at render time via isShiftActive in the renderer),
     * but the character actually inserted must also be resolved at CLICK
     * time (getShiftState), not baked in when the layout list was built —
     * otherwise shift toggles stop affecting already-built onClick closures.
     */
    fun getLettersLayout(
        getShiftState: () -> ShiftState,
        onKeyPressed: () -> Unit,
        onModeChange: (KeyboardMode) -> Unit
    ): List<KeyRowSpec> {
        fun letterKey(char: String) = KeySpec.TextKey(char) { conn ->
            val toInsert = if (getShiftState() != ShiftState.OFF) char.uppercase() else char
            conn.commitText(toInsert)
            onKeyPressed()
        }

        return listOf(
            KeyRowSpec(KeyLayouts.LETTERS_ROW_1.map { letterKey(it) }),
            KeyRowSpec(KeyLayouts.LETTERS_ROW_2.map { letterKey(it) }, horizontalPadding = 16.dp),
            KeyRowSpec(
                buildList {
                    add(KeySpec.Shift())
                    addAll(KeyLayouts.LETTERS_ROW_3.map { letterKey(it) })
                    add(KeySpec.Backspace())
                }
            ),
            KeyRowSpec(
                listOf(
                    KeySpec.TextKey("1!?", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) },
                    KeySpec.TextKey(",") { it.commitText(",") },
                    KeySpec.Space(weight = 4f),
                    KeySpec.TextKey(".") { it.commitText(".") },
                    KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, R.string.keyboard_enter, weight = 1.5f) { it.sendEnter() }
                )
            )
        )
    }

    fun getSymbols1Layout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(KeyLayouts.SYMBOLS_1_ROW_1.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(KeyLayouts.SYMBOLS_1_ROW_2.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(
            buildList {
                add(KeySpec.TextKey("=\\<", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_2) })
                addAll(KeyLayouts.SYMBOLS_1_ROW_3.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } })
                add(KeySpec.Backspace())
            }
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey(",") { it.commitText(",") },
                KeySpec.TextKey("123", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.NUMBERS) },
                KeySpec.Space(weight = 3f),
                KeySpec.TextKey(".") { it.commitText(".") },
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, R.string.keyboard_enter, weight = 1f) { it.sendEnter() }
            )
        )
    )

    fun getSymbols2Layout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(KeyLayouts.SYMBOLS_2_ROW_1.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(KeyLayouts.SYMBOLS_2_ROW_2.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(
            buildList {
                add(KeySpec.TextKey("1!?", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) })
                addAll(KeyLayouts.SYMBOLS_2_ROW_3.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } })
                add(KeySpec.Backspace())
            }
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey("<") { it.commitText("<") },
                KeySpec.TextKey("123", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.NUMBERS) },
                KeySpec.Space(weight = 3f),
                KeySpec.TextKey(">") { it.commitText(">") },
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, R.string.keyboard_enter, weight = 1f) { it.sendEnter() }
            )
        )
    )

    fun getNumbersLayout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("+") { it.commitText("+") },
                KeySpec.TextKey("-") { it.commitText("-") },
                KeySpec.TextKey("1") { it.commitText("1") },
                KeySpec.TextKey("2") { it.commitText("2") },
                KeySpec.TextKey("3") { it.commitText("3") },
                KeySpec.TextKey(",") { it.commitText(",") }
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("*") { it.commitText("*") },
                KeySpec.TextKey("/") { it.commitText("/") },
                KeySpec.TextKey("4") { it.commitText("4") },
                KeySpec.TextKey("5") { it.commitText("5") },
                KeySpec.TextKey("6") { it.commitText("6") },
                KeySpec.TextKey(".") { it.commitText(".") }
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("1!?", isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) },
                KeySpec.TextKey("%") { it.commitText("%") },
                KeySpec.TextKey("7") { it.commitText("7") },
                KeySpec.TextKey("8") { it.commitText("8") },
                KeySpec.TextKey("9") { it.commitText("9") },
                KeySpec.Backspace(weight = 1f)
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey("=") { it.commitText("=") },
                KeySpec.TextKey("0") { it.commitText("0") },
                KeySpec.Space(weight = 2.5f),
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, R.string.keyboard_enter, weight = 1.2f) { it.sendEnter() }
            )
        )
    )
}
