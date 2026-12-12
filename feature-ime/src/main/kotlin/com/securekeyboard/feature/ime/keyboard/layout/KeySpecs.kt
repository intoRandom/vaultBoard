// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/keyboard/layout/KeySpecs.kt

package com.securekeyboard.feature.ime.keyboard.layout

import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.securekeyboard.feature.ime.keyboard.KeyboardInputConnection

enum class ShiftState { OFF, ONCE, LOCKED }

// --- Modelos de Datos para el Layout Unificado ---
sealed interface KeySpec {
    val weight: Float

    data class TextKey(
        val label: String,
        val uppercaseLabel: String = label.uppercase(),
        override val weight: Float = 1f,
        val isFunctionKey: Boolean = false,
        val onClick: (connection: KeyboardInputConnection) -> Unit
    ) : KeySpec

    data class IconKey(
        val icon: ImageVector,
        val contentDescription: String,
        override val weight: Float = 1.5f,
        val isFunctionKey: Boolean = true,
        val onClick: (connection: KeyboardInputConnection) -> Unit
    ) : KeySpec

    data class Backspace(override val weight: Float = 1.5f) : KeySpec
    data class Space(override val weight: Float = 4f) : KeySpec
    data class Shift(override val weight: Float = 1.5f) : KeySpec
}

internal data class KeyRowSpec(
    val keys: List<KeySpec>,
    val horizontalPadding: Dp = 0.dp
)
