// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/CapturePolicy.kt

package com.vaultboard.feature.ime.service

import android.text.InputType

/**
 * When the keyboard window blocks screenshots (docs/design.md §10). Blocking it prevents capturing the
 * app underneath, so by default it is only done at sensitive moments.
 */
internal object CapturePolicy {

    /** [strict] is null until the preference has been read: it blocks as a precaution. */
    fun shouldBlock(strict: Boolean?, inOwnUi: Boolean, passwordField: Boolean): Boolean =
        strict != false || inOwnUi || passwordField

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
