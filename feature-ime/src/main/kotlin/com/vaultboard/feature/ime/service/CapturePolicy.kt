// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/CapturePolicy.kt

package com.vaultboard.feature.ime.service

import android.text.InputType

/**
 * Cuándo bloquea capturas la ventana del teclado (definitions.md §10). Bloquearla impide capturar
 * la app de debajo, así que por defecto solo se hace en momentos sensibles.
 */
internal object CapturePolicy {

    /** [strict] es null mientras no se ha leído la preferencia: se bloquea por precaución. */
    fun shouldBlock(strict: Boolean?, inOwnUi: Boolean, passwordField: Boolean, clipboardOpen: Boolean): Boolean =
        strict != false || inOwnUi || passwordField || clipboardOpen

    fun isPasswordField(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
