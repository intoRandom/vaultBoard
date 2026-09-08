// app/src/main/kotlin/com/securekeyboard/app/ui/qr/QrHandshakeScreen.kt
package com.securekeyboard.app.ui.qr

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.securekeyboard.coreformat.QrPayload

/**
 * Orchestrates the CP3 handshake. Two independent paths, chosen up front —
 * this device is either the INITIATOR or the RESPONDER, never both in the
 * same session:
 *
 *   INITIATOR: show my INIT QR -> scan their RESPONSE -> validate -> derive secret
 *   RESPONDER: scan their INIT  -> show my RESPONSE QR -> derive secret
 *
 * This screen never touches biometrics, passphrase, or the raw private key.
 * By the time a user reaches this screen, the app-level unlock gate has
 * already run (once per app open) — [deriveSharedSecret] is a plain
 * synchronous function backed by an already-authenticated session, not a
 * trigger for a new prompt. That keeps this screen's only responsibility the
 * QR/handshake flow itself.
 */
private enum class HandshakeStep {
    CHOOSING_ROLE,
    SHOWING_MY_INIT,
    SCANNING_FOR_RESPONSE,
    SCANNING_FOR_INIT,
    SHOWING_MY_RESPONSE,
    DONE,
    ERROR
}

@Composable
fun QrHandshakeScreen(
    localPublicKey: ByteArray,
    deriveSharedSecret: (remotePublicKey: ByteArray) -> ByteArray,
    onSharedSecretDerived: (ByteArray) -> Unit
) {
    var step by remember { mutableStateOf(HandshakeStep.CHOOSING_ROLE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var myInit by remember { mutableStateOf<QrPayload.Init?>(null) }

    fun fail(message: String) {
        errorMessage = message
        step = HandshakeStep.ERROR
    }

    fun finish(remotePublicKey: ByteArray, nextStep: HandshakeStep) {
        onSharedSecretDerived(deriveSharedSecret(remotePublicKey))
        step = nextStep
    }

    fun handleResponseScan(result: QrScanResult) {
        val init = myInit ?: return fail("Estado inválido: falta el código propio.")
        when (result) {
            is QrScanResult.Failure -> fail(result.reason)
            is QrScanResult.Success -> {
                when (val validation = QrHandshakeValidator.validateResponse(init, result.payload)) {
                    is QrHandshakeValidator.ValidationResult.Error -> fail(validation.message)
                    QrHandshakeValidator.ValidationResult.Ok ->
                        finish(result.payload.publicKey, HandshakeStep.DONE)
                }
            }
        }
    }

    fun handleInitScan(result: QrScanResult) {
        when (result) {
            is QrScanResult.Failure -> fail(result.reason)
            is QrScanResult.Success -> {
                val payload = result.payload
                when {
                    payload !is QrPayload.Init ->
                        fail("Se esperaba un código de invitación, no una respuesta.")
                    payload.version < QrPayload.CURRENT_VERSION ->
                        fail("El otro dispositivo tiene una versión desactualizada. Debe actualizar la app.")
                    payload.version > QrPayload.CURRENT_VERSION ->
                        fail("Tu versión de la app está desactualizada. Actualiza para continuar.")
                    else ->
                        finish(payload.publicKey, HandshakeStep.SHOWING_MY_RESPONSE)
                }
            }
        }
    }

    val pickImageForResponse = rememberQrImagePickerLauncher(onResult = ::handleResponseScan)
    val pickImageForInit = rememberQrImagePickerLauncher(onResult = ::handleInitScan)

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        when (step) {
            HandshakeStep.CHOOSING_ROLE -> {
                Button(onClick = {
                    myInit = QrPayload.Init(
                        version = QrPayload.CURRENT_VERSION,
                        publicKey = localPublicKey,
                        ratchetMode = 0
                    )
                    step = HandshakeStep.SHOWING_MY_INIT
                }) { Text("Agregar contacto (iniciar)") }

                Button(onClick = { step = HandshakeStep.SCANNING_FOR_INIT }) {
                    Text("Escanear código de un contacto")
                }
            }

            HandshakeStep.SHOWING_MY_INIT -> {
                QrCodeDisplay(payload = myInit!!)
                Button(onClick = { step = HandshakeStep.SCANNING_FOR_RESPONSE }) {
                    Text("Ya me escaneó, ahora escanear su respuesta")
                }
            }

            HandshakeStep.SCANNING_FOR_RESPONSE -> {
                Column(modifier = Modifier.weight(1f)) {
                    QrScanScreen(onResult = ::handleResponseScan)
                }
                Button(onClick = pickImageForResponse) { Text("Subir imagen en su lugar") }
            }

            HandshakeStep.SCANNING_FOR_INIT -> {
                Column(modifier = Modifier.weight(1f)) {
                    QrScanScreen(onResult = ::handleInitScan)
                }
                Button(onClick = pickImageForInit) { Text("Subir imagen en su lugar") }
            }

            HandshakeStep.SHOWING_MY_RESPONSE -> {
                QrCodeDisplay(
                    payload = QrPayload.Response(
                        version = QrPayload.CURRENT_VERSION,
                        publicKey = localPublicKey
                    )
                )
                Text("Muéstrale este código para completar el intercambio.")
            }

            HandshakeStep.DONE -> Text("Contacto agregado correctamente.")

            HandshakeStep.ERROR -> {
                Text(errorMessage ?: "Error desconocido")
                Button(onClick = { step = HandshakeStep.CHOOSING_ROLE }) { Text("Reintentar") }
            }
        }
    }
}

@Composable
private fun QrCodeDisplay(payload: QrPayload) {
    val bitmap = remember(payload) { QrCodeGenerator.generateBitmap(payload) }
    Image(bitmap = bitmap.asImageBitmap(), contentDescription = "Código QR")
}