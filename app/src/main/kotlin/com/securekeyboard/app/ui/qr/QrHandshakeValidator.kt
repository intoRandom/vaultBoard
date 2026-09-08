// app/src/main/kotlin/com/securekeyboard/app/ui/qr/QrHandshakeValidator.kt
package com.securekeyboard.app.ui.qr

import com.securekeyboard.coreformat.QrIncompatibilityReason
import com.securekeyboard.coreformat.QrPayload

/**
 * UI-facing validation for the two-step INIT -> RESPONSE handshake (CP3).
 * Wraps core-format's compatibility check and adds the "wrong type scanned"
 * case, translating both into user-facing messages.
 */
object QrHandshakeValidator {

    sealed class ValidationResult {
        object Ok : ValidationResult()
        data class Error(val message: String) : ValidationResult()
    }

    fun validateResponse(
        init: QrPayload.Init,
        scanned: QrPayload
    ): ValidationResult {
        if (scanned !is QrPayload.Response) {
            return ValidationResult.Error(
                "El código escaneado no es una respuesta válida. Pide al otro dispositivo que genere su QR de respuesta."
            )
        }

        val incompatibility = QrPayload.checkResponseCompatibility(init, scanned)
        return when (incompatibility) {
            null -> ValidationResult.Ok
            QrIncompatibilityReason.LOCAL_VERSION_TOO_OLD ->
                ValidationResult.Error("Tu versión de la app está desactualizada. Actualiza para continuar.")
            QrIncompatibilityReason.REMOTE_VERSION_TOO_OLD ->
                ValidationResult.Error("El otro dispositivo tiene una versión desactualizada. Debe actualizar la app.")
            QrIncompatibilityReason.WRONG_TYPE ->
                ValidationResult.Error("Código QR incompatible.")
        }
    }
}