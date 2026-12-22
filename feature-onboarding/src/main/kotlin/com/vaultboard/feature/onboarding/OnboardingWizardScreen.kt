// feature-onboarding/src/main/kotlin/com/vaultboard/feature/onboarding/OnboardingWizardScreen.kt

package com.vaultboard.feature.onboarding

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coresession.auth.BiometricAvailability
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.SecurityLevelSelector
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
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
    var missingLevel by remember { mutableStateOf(false) }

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
                    description = "Choose how your encrypted messages are protected on this device. You can change it later in Settings.",
                    blocks = listOf(
                            {
                                SecurityLevelSelector(
                                        selected = selectedLevel,
                                        onSelected = {
                                            selectedLevel = it
                                            missingLevel = false
                                        },
                                        error = if (missingLevel) "Choose a security level to continue" else null
                                )
                            },
                            {
                                PrimaryButton("Continue", onClick = {
                                    val level = selectedLevel
                                    if (level == null) missingLevel = true
                                    else step = WizardStep.SettingUp(level)
                                })
                            }
                    )
            )
        }
        is WizardStep.SettingUp -> {
            MenuScreen(
                    title = "vaultBoard",
                    description =
                            if (current.level == SecurityLevel.LOW) "Confirm your identity to finish the setup."
                            else "Create the passphrase that protects your data. It can't be recovered if you forget it.",
                    onBack = { step = WizardStep.SelectLevel },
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
                            {
                                ErrorBlock(
                                        current.message,
                                        actionLabel = "Retry",
                                        onAction = { step = WizardStep.SelectLevel }
                                )
                            }
                    )
            )
        }
        else -> Unit
    }
}
