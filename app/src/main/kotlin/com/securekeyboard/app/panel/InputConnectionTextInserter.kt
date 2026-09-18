// app/src/main/kotlin/com/securekeyboard/app/panel/InputConnectionTextInserter.kt

package com.securekeyboard.app.panel

import android.inputmethodservice.InputMethodService

/** Inserta directamente en el input activo del host (doc 13.5) vía el InputConnection del Service. */
class InputConnectionTextInserter(private val service: InputMethodService) : TextInserter {
    override fun commitText(text: String) {
        service.currentInputConnection?.commitText(text, 1)
    }
}