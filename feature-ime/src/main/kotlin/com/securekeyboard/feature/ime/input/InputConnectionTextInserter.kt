// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/input/InputConnectionTextInserter.kt

package com.securekeyboard.feature.ime.input

import android.inputmethodservice.InputMethodService

/** Inserta directamente en el input activo del host (doc 13.5) vía el InputConnection del Service. */
class InputConnectionTextInserter(private val service: InputMethodService) : TextInserter {
    override fun commitText(text: String) {
        service.currentInputConnection?.commitText(text, 1)
    }
}