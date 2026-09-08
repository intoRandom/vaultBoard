// app/src/main/kotlin/com/securekeyboard/app/session/LoginScreen.kt

package com.securekeyboard.app.session

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private sealed class LoginStep {
    object EnterPassphrase : LoginStep()
    object Authenticating : LoginStep()
    data class Error(val message: String) : LoginStep()
}

@Composable
fun LoginScreen(
        level: SecurityLevel,
        unlockController: AppUnlockController,
        sessionVault: SessionVault,
        onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf<LoginStep>(LoginStep.EnterPassphrase) }
    var passphrase by remember { mutableStateOf("") }

    when (val current = step) {
        is LoginStep.EnterPassphrase -> {
            Column(modifier = androidx.compose.ui.Modifier.padding(24.dp)) {
                if (level != SecurityLevel.LOW) {
                    TextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Passphrase") }
                    )
                }
                Button(onClick = { step = LoginStep.Authenticating }) { Text("Continuar") }
            }
        }
        is LoginStep.Authenticating -> {
            Text("Verificando...")
            LaunchedEffect(Unit) {
                try {
                    val effectivePassphrase = if (level == SecurityLevel.LOW) "" else passphrase
                    val innerWrapped = unlockController.resolveInnerWrapped(effectivePassphrase)
                    val cipher = unlockController.buildDecryptCipher(innerWrapped.iv)

                    val deferred = BiometricGateChannel.request(cipher)
                    context.startActivity(
                            Intent(context, BiometricGateActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )

                    when (val outcome = deferred.await()) {
                        is BiometricUnlockOutcome.Success -> {
                            val authenticatedCipher = outcome.authenticatedCipher
                                ?: return@LaunchedEffect run { step = LoginStep.Error("Sin cipher autenticado") }
                            sessionVault.changeLevel(level)
                            unlockController.completeUnlock(authenticatedCipher, innerWrapped)
                            unlockController.syncLevelWithDb()
                            onUnlocked()
                        }
                        is BiometricUnlockOutcome.Failure -> step = LoginStep.Error(outcome.message)
                        is BiometricUnlockOutcome.Cancelled -> step = LoginStep.EnterPassphrase
                    }
                } catch (e: Exception) {
                    step = LoginStep.Error(e.message ?: "Error desconocido")
                }
            }
        }
        is LoginStep.Error -> {
            Column(modifier = androidx.compose.ui.Modifier.padding(24.dp)) {
                Text(current.message)
                Button(onClick = { step = LoginStep.EnterPassphrase }) { Text("Reintentar") }
            }
        }
    }
}
