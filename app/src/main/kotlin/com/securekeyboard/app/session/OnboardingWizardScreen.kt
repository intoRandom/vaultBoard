// app/src/main/kotlin/com/securekeyboard/app/session/OnboardingWizardScreen.kt

package com.securekeyboard.app.session

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import javax.crypto.Cipher

private sealed class WizardStep {
    object CheckingBiometricAvailability : WizardStep()
    object BiometricUnavailablePlaceholder : WizardStep()
    object SelectLevel : WizardStep()
    data class EnterPassphrase(val level: SecurityLevel) : WizardStep()
    data class Creating(val level: SecurityLevel, val passphrase: String) : WizardStep()
    data class Error(val message: String) : WizardStep()
}

@Composable
fun OnboardingWizardScreen(
        onCompleted: (level: SecurityLevel, passphrase: String, cipher: Cipher) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf<WizardStep>(WizardStep.CheckingBiometricAvailability) }
    var selectedLevel by remember { mutableStateOf<SecurityLevel?>(null) }

    when (val current = step) {
        is WizardStep.CheckingBiometricAvailability -> {
            LaunchedEffect(Unit) {
                step =
                        if (BiometricAvailability.isAvailable(context)) {
                            WizardStep.SelectLevel
                        } else {
                            WizardStep.BiometricUnavailablePlaceholder
                        }
            }
        }
        is WizardStep.BiometricUnavailablePlaceholder -> {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Esta app requiere biometría configurada en el dispositivo para funcionar.")
            }
        }
        is WizardStep.SelectLevel -> {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Bienvenido. Elige tu nivel de seguridad:")

                val levels =
                        listOf(
                                SecurityLevel.LOW to "Low: solo biometría para desbloquear.",
                                SecurityLevel.MEDIUM to
                                        "Medium: biometría + passphrase una vez por sesión.",
                                SecurityLevel.HIGH to
                                        "High: biometría + passphrase en cada acción crítica."
                        )

                levels.forEach { (level, description) ->
                    Column(
                            modifier =
                                    Modifier.selectable(
                                            selected = selectedLevel == level,
                                            onClick = { selectedLevel = level }
                                    )
                    ) {
                        RadioButton(
                                selected = selectedLevel == level,
                                onClick = { selectedLevel = level }
                        )
                        Text(description)
                    }
                }

                Button(
                        onClick = {
                            val level = selectedLevel ?: return@Button
                            step =
                                    if (level == SecurityLevel.LOW) {
                                        WizardStep.Creating(level, "")
                                    } else {
                                        WizardStep.EnterPassphrase(level)
                                    }
                        },
                        enabled = selectedLevel != null
                ) { Text("Continuar") }
            }
        }
        is WizardStep.EnterPassphrase -> {
            var passphrase by remember { mutableStateOf("") }
            var confirmation by remember { mutableStateOf("") }
            var errors by remember { mutableStateOf(emptyList<String>()) }

            Column(modifier = Modifier.padding(24.dp)) {
                TextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Passphrase") }
                )
                TextField(
                        value = confirmation,
                        onValueChange = { confirmation = it },
                        label = { Text("Confirmar passphrase") }
                )

                errors.forEach { Text(it) }

                Button(
                        onClick = {
                            val validationErrors =
                                    PassphraseValidator.validate(passphrase, confirmation)
                            if (validationErrors.isEmpty()) {
                                step = WizardStep.Creating(current.level, passphrase)
                            } else {
                                errors = validationErrors
                            }
                        }
                ) { Text("Continuar") }
            }
        }
        is WizardStep.Creating -> {
            Text("Configurando...")
            LaunchedEffect(Unit) {
                val dbKeyProvider = com.securekeyboard.corestorage.DbKeyProvider()
                dbKeyProvider.ensureWrappingKeyExists()
                val encryptCipher = dbKeyProvider.createEncryptCipher()

                val deferred = BiometricGateChannel.request(encryptCipher)
                context.startActivity(
                        Intent(context, BiometricGateActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )

                when (val outcome = deferred.await()) {
                    is BiometricUnlockOutcome.Success -> {
                        val authenticatedCipher = outcome.authenticatedCipher
                        if (authenticatedCipher == null) {
                            step = WizardStep.Error("Sin cipher autenticado")
                        } else {
                            onCompleted(current.level, current.passphrase, authenticatedCipher)
                        }
                    }
                    is BiometricUnlockOutcome.Failure -> step = WizardStep.Error(outcome.message)
                    is BiometricUnlockOutcome.Cancelled -> step = WizardStep.SelectLevel
                }
            }
        }
        is WizardStep.Error -> {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(current.message)
                Button(onClick = { step = WizardStep.SelectLevel }) { Text("Reintentar") }
            }
        }
    }
}
