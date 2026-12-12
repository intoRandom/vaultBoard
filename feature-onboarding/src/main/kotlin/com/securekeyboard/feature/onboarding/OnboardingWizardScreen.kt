// feature-onboarding/src/main/kotlin/com/securekeyboard/feature/onboarding/OnboardingWizardScreen.kt

package com.securekeyboard.feature.onboarding

import com.securekeyboard.coresession.auth.BiometricAvailability
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen

import com.securekeyboard.coredomain.model.SecurityLevel

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import javax.crypto.Cipher

private sealed class WizardStep {
    object CheckingBiometricAvailability : WizardStep()
    object BiometricUnavailablePlaceholder : WizardStep()
    object SelectLevel : WizardStep()
    data class SettingUp(val level: SecurityLevel) : WizardStep()
    data class Error(val message: String) : WizardStep()
}


@Composable
fun OnboardingWizardScreen(
        onCompleted: (level: SecurityLevel, passphrase: String, cipher: Cipher) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf<WizardStep>(WizardStep.CheckingBiometricAvailability) }
    var selectedLevel by remember { mutableStateOf<SecurityLevel?>(null) }

    if (step is WizardStep.CheckingBiometricAvailability) {
        LaunchedEffect(Unit) {
            step =
                    if (BiometricAvailability.isAvailable(context)) {
                        WizardStep.SelectLevel
                    } else {
                        WizardStep.BiometricUnavailablePlaceholder
                    }
        }
        return
    }

    if (step is WizardStep.BiometricUnavailablePlaceholder) {
        MenuScreen(
                title = "vaultBoard",
                blocks = listOf {
                    Text("This app requires biometrics set up on this device to work.")
                }
        )
        return
    }

    when (val current = step) {
        is WizardStep.SelectLevel -> {
            MenuScreen(
                    title = "vaultBoard",
                    blocks = listOf(
                            { Text("Choose your security level:") },
                            {
                                val levels =
                                        listOf(
                                                SecurityLevel.LOW to "Low: biometrics only to unlock.",
                                                SecurityLevel.MEDIUM to
                                                        "Medium: biometrics + passphrase once per session.",
                                                SecurityLevel.HIGH to
                                                        "High: biometrics + passphrase for every critical action."
                                        )

                                Column(
                                        horizontalAlignment = Alignment.Start,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    levels.forEach { (level, description) ->
                                        Row(
                                                verticalAlignment = Alignment.CenterVertically,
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
                                }
                            },
                            {
                                Button(
                                        onClick = {
                                            val level = selectedLevel ?: return@Button
                                            step = WizardStep.SettingUp(level)
                                        },
                                        enabled = selectedLevel != null,
                                        modifier = Modifier.fillMaxWidth()
                                ) { Text("Continue") }
                            }
                    )
            )
        }
        is WizardStep.SettingUp -> {
            MenuScreen(
                    title = "vaultBoard",
                    blocks = listOf(
                            {
                                SecurityAuthBlock(
                                        mode = AuthBlockMode.SETUP_NEW,
                                        currentLevel = current.level,
                                        onReady = { result ->
                                            val cipher = result.authenticatedCipher
                                            if (cipher == null) {
                                                step = WizardStep.Error("No authenticated cipher")
                                            } else {
                                                onCompleted(
                                                        current.level,
                                                        result.newPassphrase ?: "",
                                                        cipher
                                                )
                                            }
                                        },
                                        onError = { message -> step = WizardStep.Error(message) },
                                        onCancelled = { step = WizardStep.SelectLevel }
                                )
                            }
                    )
            )
        }
        is WizardStep.Error -> {
            MenuScreen(
                    title = "vaultBoard",
                    blocks = listOf(
                            { Text(current.message, color = MaterialTheme.colorScheme.error) },
                            {
                                Button(
                                        onClick = { step = WizardStep.SelectLevel },
                                        modifier = Modifier.fillMaxWidth()
                                ) { Text("Retry") }
                            }
                    )
            )
        }
        else -> Unit
    }
}
