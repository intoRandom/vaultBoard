// feature-onboarding/src/main/kotlin/com/vaultboard/feature/onboarding/OnboardingWizardScreen.kt

package com.vaultboard.feature.onboarding

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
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
    data class Error(@param:StringRes val message: Int) : WizardStep()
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
                title = stringResource(R.string.app_title),
                blocks = listOf {
                    Text(stringResource(R.string.wizard_biometrics_required))
                }
        )
        return
    }

    when (val current = step) {
        is WizardStep.SelectLevel -> {
            MenuScreen(
                    title = stringResource(R.string.app_title),
                    description = stringResource(R.string.wizard_level_description),
                    blocks = listOf(
                            {
                                SecurityLevelSelector(
                                        selected = selectedLevel,
                                        onSelected = {
                                            selectedLevel = it
                                            missingLevel = false
                                        },
                                        error = if (missingLevel) stringResource(R.string.wizard_level_required) else null
                                )
                            },
                            {
                                PrimaryButton(stringResource(R.string.action_continue), onClick = {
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
                    title = stringResource(R.string.app_title),
                    description =
                            if (current.level == SecurityLevel.LOW) stringResource(R.string.wizard_low_description)
                            else stringResource(R.string.wizard_passphrase_description),
                    onBack = { step = WizardStep.SelectLevel },
                    blocks = listOf(
                            {
                                SecurityAuthBlock(
                                        mode = AuthBlockMode.SETUP_NEW,
                                        currentLevel = current.level,
                                        onReady = { result ->
                                            val cipher = result.authenticatedCipher
                                            if (cipher == null) {
                                                step = WizardStep.Error(R.string.error_generic)
                                            } else {
                                                onCompleted(
                                                        current.level,
                                                        result.newPassphrase ?: "",
                                                        cipher
                                                )
                                            }
                                        },
                                        onCancelled = { step = WizardStep.SelectLevel }
                                )
                            }
                    )
            )
        }
        is WizardStep.Error -> {
            MenuScreen(
                    title = stringResource(R.string.app_title),
                    blocks = listOf(
                            {
                                ErrorBlock(
                                        stringResource(current.message),
                                        actionLabel = stringResource(R.string.action_retry),
                                        onAction = { step = WizardStep.SelectLevel }
                                )
                            }
                    )
            )
        }
        else -> Unit
    }
}
