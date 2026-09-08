// app/src/main/kotlin/com/securekeyboard/app/test/QrTestActivity.kt
package com.securekeyboard.app.test

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.securekeyboard.app.ui.qr.QrHandshakeScreen
import com.securekeyboard.corecrypto.IdentityGenerator
import com.securekeyboard.corecrypto.KeyAgreement
import java.security.MessageDigest

/**
 * CP3 validation-only screen — NOT part of the final UI, same role
 * CryptoTestActivity played for CP2.
 *
 * Uses an in-memory test identity (no Keystore, no biometrics, no
 * passphrase) so the QR/ECDH handshake can be validated on real devices
 * in isolation from AppUnlockScreen/AppSession, which are separate,
 * not-yet-closed checkpoints.
 *
 * Displays a truncated hash of the derived shared secret instead of the raw
 * value, so two devices can visually confirm a match without printing
 * sensitive material to screen/logs.
 */
class QrTestActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val testIdentity = IdentityGenerator.generateIdentity()

        setContent {
            QrTestScreen(
                localPublicKey = testIdentity.publicKey,
                deriveSharedSecret = { remotePublicKey ->
                    KeyAgreement.deriveSharedSecret(testIdentity.privateKey, remotePublicKey)
                }
            )
        }
    }
}

@Composable
private fun QrTestScreen(
    localPublicKey: ByteArray,
    deriveSharedSecret: (ByteArray) -> ByteArray
) {
    var derivedSecretHash by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.padding(16.dp)) {
        derivedSecretHash?.let {
            Text("Secreto derivado (hash corto): $it")
            Text("Compara este valor con el otro dispositivo.")
        }

        QrHandshakeScreen(
            localPublicKey = localPublicKey,
            deriveSharedSecret = deriveSharedSecret,
            onSharedSecretDerived = { secret ->
                derivedSecretHash = shortHash(secret)
            }
        )
    }
}

private fun shortHash(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }.take(12)
}