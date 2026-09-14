// app/src/main/kotlin/com/securekeyboard/app/ui/qr/QrHandshakeValidator.kt
package com.securekeyboard.app.ui.qr

import com.securekeyboard.coreformat.QrIncompatibilityReason
import com.securekeyboard.coreformat.QrPayload

object QrHandshakeValidator {

    sealed class ValidationResult {
        object Ok : ValidationResult()
        data class Error(val message: String) : ValidationResult()
    }

    fun validateResponse(init: QrPayload.Init, scanned: QrPayload): ValidationResult {
        if (scanned !is QrPayload.Response) {
            return ValidationResult.Error(
                    "The scanned code isn't a valid response. Ask the other device to generate its response QR."
            )
        }

        val incompatibility = QrPayload.checkResponseCompatibility(init, scanned)
        return when (incompatibility) {
            null -> ValidationResult.Ok
            QrIncompatibilityReason.LOCAL_VERSION_TOO_OLD ->
                    ValidationResult.Error("Your app version is outdated. Update to continue.")
            QrIncompatibilityReason.REMOTE_VERSION_TOO_OLD ->
                    ValidationResult.Error(
                            "The other device has an outdated app version. It needs to update."
                    )
            QrIncompatibilityReason.WRONG_TYPE -> ValidationResult.Error("Incompatible QR code.")
        }
    }
}
