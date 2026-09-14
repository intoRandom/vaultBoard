// app/src/main/kotlin/com/securekeyboard/app/ui/qr/QrHandshakeScreen.kt

package com.securekeyboard.app.ui.qr

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securekeyboard.app.session.CriticalActionGate
import com.securekeyboard.app.session.CriticalActionResult
import com.securekeyboard.app.session.EntryController
import com.securekeyboard.app.session.MainDataController
import com.securekeyboard.app.session.SecurityLevel
import com.securekeyboard.app.ui.components.HandshakeAuthGate
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.launch

/**
 * Three independent flows (doc section 5 + follow-ups):
 *  - Initiator, part 1 (CREATE): generate INIT, persist as pending, show QR.
 *  - Initiator, part 2 (CONTINUE_PENDING): scan/upload RESPONSE, validate, HandshakeAuthGate,
 *    derive shared secret, save contact.
 *  - Responder (RESPOND): scan/upload INIT, validate, HandshakeAuthGate, derive shared secret,
 *    save contact, show RESPONSE QR back.
 *
 * Entering this screen at all touches the DB (reading local public key, persisting pending) — a
 * critical action gated the same way as any other (CriticalActionGate: biometrics on Low/Medium,
 * passphrase on High), run once up front. Completing the handshake itself additionally requires
 * HandshakeAuthGate, since only that step touches the identity private key.
 */
private sealed class FlowStep {
    object Gating : FlowStep()
    object ChoosingRole : FlowStep()
    object ShowingInit : FlowStep()
    object ScanningForResponse : FlowStep()
    object ScanningForInit : FlowStep()
    data class EnterName(val remotePublicKey: ByteArray, val showResponseAfter: Boolean) : FlowStep()
    data class Authorizing(
        val remotePublicKey: ByteArray,
        val contactName: String,
        val showResponseAfter: Boolean
    ) : FlowStep()
    data class ShowingResponse(val localPublicKey: ByteArray) : FlowStep()
    object Done : FlowStep()
    data class Error(val message: String) : FlowStep()
}

@Composable
fun QrHandshakeScreen(
    level: SecurityLevel,
    hasPendingHandshake: Boolean,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    criticalActionGate: CriticalActionGate,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<FlowStep>(FlowStep.Gating) }
    var freshDbKey by remember { mutableStateOf<ByteArray?>(null) }

    fun fail(message: String) {
        step = FlowStep.Error(message)
    }

    fun goBack(target: FlowStep) {
        step = target
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (step !is FlowStep.Gating) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
                }
                Text("Add contact", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        when (val current = step) {
            is FlowStep.Gating -> {
                // Doc: entering this screen touches the DB — generic critical-action gate, once.
                if (level == SecurityLevel.LOW || level == SecurityLevel.MEDIUM) {
                    LaunchedEffect(Unit) {
                        when (val result = criticalActionGate.authorizeLowOrMedium(context)) {
                            is CriticalActionResult.Authorized -> step = FlowStep.ChoosingRole
                            is CriticalActionResult.Denied -> fail(result.message)
                            is CriticalActionResult.Cancelled -> onCancel()
                            else -> fail("Unexpected result")
                        }
                    }
                } else {
                    // High: reuse HandshakeAuthGate's passphrase+biometric path to derive a fresh
                    // DB_KEY up front — the same fresh key is then reused for every DB touch in this
                    // screen's session, avoiding re-deriving per action.
                    HandshakeAuthGate(
                        level = level,
                        entryController = entryController,
                        onReady = { _, freshKeyForHigh ->
                            freshDbKey = freshKeyForHigh
                            step = FlowStep.ChoosingRole
                        },
                        onError = { message -> fail(message) },
                        onCancelled = onCancel
                    )
                }
            }

            is FlowStep.ChoosingRole -> {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        scope.launch {
                            try {
                                val mainData = handshakeController.recordPendingInit(
                                    version = QrPayload.CURRENT_VERSION.toInt(),
                                    ratchetMode = 0,
                                    freshDbKeyForHigh = freshDbKey
                                )
                                mainDataController.setData(mainData.contacts, mainData.pendingHandshake)
                                step = FlowStep.ShowingInit
                            } catch (e: Exception) {
                                fail(e.message ?: "Unknown error")
                            }
                        }
                    }) { Text("Create invitation") }

                    if (hasPendingHandshake) {
                        Button(onClick = { step = FlowStep.ScanningForResponse }) {
                            Text("Continue pending invitation")
                        }
                    }

                    Button(onClick = { step = FlowStep.ScanningForInit }) {
                        Text("Scan a contact's code")
                    }
                }
            }

            is FlowStep.ShowingInit -> {
                var localPublicKey by remember { mutableStateOf<ByteArray?>(null) }
                LaunchedEffect(Unit) {
                    localPublicKey = handshakeController.readLocalPublicKey(freshDbKey)
                }

                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val key = localPublicKey
                    if (key != null) {
                        QrCodeDisplay(
                            payload = QrPayload.Init(
                                version = QrPayload.CURRENT_VERSION,
                                publicKey = key,
                                ratchetMode = 0
                            )
                        )
                    }
                    Text("Show this code to your contact.")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { goBack(FlowStep.ChoosingRole) }) { Text("Back") }
                        Button(onClick = { step = FlowStep.ScanningForResponse }) {
                            Text("They scanned it — scan their response now")
                        }
                    }
                }
            }

            is FlowStep.ScanningForResponse -> {
                var myInit by remember { mutableStateOf<QrPayload.Init?>(null) }
                LaunchedEffect(Unit) {
                    myInit = QrPayload.Init(
                        version = QrPayload.CURRENT_VERSION,
                        publicKey = handshakeController.readLocalPublicKey(freshDbKey),
                        ratchetMode = 0
                    )
                }

                fun handleResult(result: QrScanResult) {
                    val init = myInit ?: return fail("Invalid state: missing local code.")
                    when (result) {
                        is QrScanResult.Failure -> fail(result.reason)
                        is QrScanResult.Success -> {
                            when (val validation = QrHandshakeValidator.validateResponse(init, result.payload)) {
                                is QrHandshakeValidator.ValidationResult.Error -> fail(validation.message)
                                QrHandshakeValidator.ValidationResult.Ok ->
                                    step = FlowStep.EnterName(
                                        remotePublicKey = (result.payload as QrPayload.Response).publicKey,
                                        showResponseAfter = false
                                    )
                            }
                        }
                    }
                }

                val pickImage = rememberQrImagePickerLauncher(onResult = ::handleResult)

                Column(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.weight(1f)) { QrScanScreen(onResult = ::handleResult) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(onClick = { goBack(FlowStep.ChoosingRole) }) { Text("Back") }
                        Button(onClick = pickImage) { Text("Upload image instead") }
                    }
                }
            }

            is FlowStep.ScanningForInit -> {
                fun handleResult(result: QrScanResult) {
                    when (result) {
                        is QrScanResult.Failure -> fail(result.reason)
                        is QrScanResult.Success -> {
                            val payload = result.payload
                            when {
                                payload !is QrPayload.Init ->
                                    fail("Expected an invitation code, not a response.")
                                payload.version < QrPayload.CURRENT_VERSION ->
                                    fail("The other device has an outdated app version. It needs to update.")
                                payload.version > QrPayload.CURRENT_VERSION ->
                                    fail("Your app version is outdated. Update to continue.")
                                else ->
                                    step = FlowStep.EnterName(
                                        remotePublicKey = payload.publicKey,
                                        showResponseAfter = true
                                    )
                            }
                        }
                    }
                }

                val pickImage = rememberQrImagePickerLauncher(onResult = ::handleResult)

                Column(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.weight(1f)) { QrScanScreen(onResult = ::handleResult) }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(onClick = { goBack(FlowStep.ChoosingRole) }) { Text("Back") }
                        Button(onClick = pickImage) { Text("Upload image instead") }
                    }
                }
            }

            is FlowStep.EnterName -> {
                var name by remember { mutableStateOf("") }
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Name this contact")
                    TextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { goBack(FlowStep.ChoosingRole) }) { Text("Back") }
                        Button(
                            onClick = {
                                step = FlowStep.Authorizing(current.remotePublicKey, name, current.showResponseAfter)
                            },
                            enabled = name.isNotBlank()
                        ) { Text("Continue") }
                    }
                }
            }

            is FlowStep.Authorizing -> {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    HandshakeAuthGate(
                        level = level,
                        entryController = entryController,
                        onReady = { passphrase, freshKeyForHigh ->
                            scope.launch {
                                try {
                                    val effectiveFreshKey = freshKeyForHigh ?: freshDbKey
                                    val localPublicKey = handshakeController.readLocalPublicKey(effectiveFreshKey)
                                    val mainData = handshakeController.completeHandshake(
                                        contactName = current.contactName,
                                        localPublicKey = localPublicKey,
                                        remotePublicKey = current.remotePublicKey,
                                        passphrase = passphrase,
                                        freshDbKeyForHigh = effectiveFreshKey
                                    )
                                    mainDataController.setData(mainData.contacts, mainData.pendingHandshake)

                                    step = if (current.showResponseAfter) {
                                        FlowStep.ShowingResponse(localPublicKey)
                                    } else {
                                        FlowStep.Done
                                    }
                                } catch (e: Exception) {
                                    fail(e.message ?: "Unknown error")
                                }
                            }
                        },
                        onError = { message -> fail(message) },
                        onCancelled = { step = FlowStep.ChoosingRole }
                    )
                }
            }

            is FlowStep.ShowingResponse -> {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrCodeDisplay(
                        payload = QrPayload.Response(
                            version = QrPayload.CURRENT_VERSION,
                            publicKey = current.localPublicKey
                        )
                    )
                    Text("Show this code to complete the exchange.")
                    Button(onClick = onFinished) { Text("Done") }
                }
            }

            is FlowStep.Done -> {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Contact added successfully.")
                    Button(onClick = onFinished) { Text("Done") }
                }
            }

            is FlowStep.Error -> {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(current.message, color = MaterialTheme.colorScheme.error)
                    Button(onClick = onCancel) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun QrCodeDisplay(payload: QrPayload) {
    val bitmap = remember(payload) { QrCodeGenerator.generateBitmap(payload) }
    Image(bitmap = bitmap.asImageBitmap(), contentDescription = "QR code")
}