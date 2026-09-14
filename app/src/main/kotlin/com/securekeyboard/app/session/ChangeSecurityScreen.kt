// app/src/main/kotlin/com/securekeyboard/app/session/ChangeSecurityScreen.kt

package com.securekeyboard.app.session

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securekeyboard.app.ui.components.PassphraseField

/**
 * Batch execution: all inputs (current passphrase if any, new level, new passphrase if any) are
 * collected first through plain UI steps with no side effects. Once "Apply" runs, a single
 * coroutine performs the whole authenticated batch — resolve envelope, biometric gate, re-wrap,
 * persist, invalidate — with no state threading between intermediate steps. Simpler to reason
 * about and maintain than passing partial results step to step.
 */
private sealed class ChangeSecurityStep {
    object CollectingInput : ChangeSecurityStep()
    object Applying : ChangeSecurityStep()
    data class Error(val message: String) : ChangeSecurityStep()
}

private enum class InputStage {
    CURRENT_PASSPHRASE,
    SELECT_LEVEL,
    NEW_PASSPHRASE
}

@Composable
fun ChangeSecurityScreen(
        controller: SecurityUpdateController,
        currentLevel: SecurityLevel,
        onCancel: () -> Unit,
        onDone: () -> Unit
) {
    val context = LocalContext.current

    var step by remember { mutableStateOf<ChangeSecurityStep>(ChangeSecurityStep.CollectingInput) }
    var inputStage by remember {
        mutableStateOf(
                if (currentLevel == SecurityLevel.LOW) InputStage.SELECT_LEVEL
                else InputStage.CURRENT_PASSPHRASE
        )
    }

    var currentPassphrase by remember { mutableStateOf("") }
    var selectedLevel by remember { mutableStateOf(currentLevel) }
    var newPassphrase by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
            }
            Text("Change security level", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (val current = step) {
                is ChangeSecurityStep.CollectingInput -> {
                    when (inputStage) {
                        InputStage.CURRENT_PASSPHRASE -> {
                            Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                        "Enter your current passphrase to continue.",
                                        modifier = Modifier.fillMaxWidth()
                                )
                                PassphraseField(
                                        value = currentPassphrase,
                                        onValueChange = { currentPassphrase = it }
                                )
                                Button(onClick = { inputStage = InputStage.SELECT_LEVEL }) {
                                    Text("Continue")
                                }
                            }
                        }
                        InputStage.SELECT_LEVEL -> {
                            Column(
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Choose the new security level:")

                                val levels =
                                        listOf(
                                                SecurityLevel.LOW to "Low: biometrics only to unlock.",
                                                SecurityLevel.MEDIUM to
                                                        "Medium: biometrics + passphrase once per session.",
                                                SecurityLevel.HIGH to
                                                        "High: biometrics + passphrase for every critical action."
                                        )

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

                                Button(
                                        onClick = {
                                            inputStage =
                                                    if (selectedLevel == SecurityLevel.LOW) {
                                                        newPassphrase = ""
                                                        step = ChangeSecurityStep.Applying
                                                        return@Button
                                                    } else {
                                                        InputStage.NEW_PASSPHRASE
                                                    }
                                        },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) { Text("Continue") }
                            }
                        }
                        InputStage.NEW_PASSPHRASE -> {
                            var confirmation by remember { mutableStateOf("") }
                            var errors by remember { mutableStateOf(emptyList<String>()) }

                            Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                PassphraseField(
                                        value = newPassphrase,
                                        onValueChange = { newPassphrase = it }
                                )
                                PassphraseField(
                                        value = confirmation,
                                        onValueChange = { confirmation = it },
                                        label = "Confirm passphrase"
                                )

                                errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }

                                Button(
                                        onClick = {
                                            val validationErrors =
                                                    PassphraseValidator.validate(
                                                            newPassphrase,
                                                            confirmation
                                                    )
                                            if (validationErrors.isEmpty()) {
                                                step = ChangeSecurityStep.Applying
                                            } else {
                                                errors = validationErrors
                                            }
                                        }
                                ) { Text("Continue") }
                            }
                        }
                    }
                }
                is ChangeSecurityStep.Applying -> {
                    Text("Applying changes...")
                    LaunchedEffect(Unit) {
                        try {
                            val effectiveCurrentPassphrase =
                                    if (currentLevel == SecurityLevel.LOW) "" else currentPassphrase
                            val innerWrapped =
                                    controller.resolveCurrentInnerWrapped(effectiveCurrentPassphrase)
                            val cipher = controller.buildDecryptCipher(innerWrapped.iv)

                            val deferred = BiometricGateChannel.request(cipher)
                            context.startActivity(
                                    Intent(context, BiometricGateActivity::class.java)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )

                            when (val outcome = deferred.await()) {
                                is BiometricUnlockOutcome.Success -> {
                                    val authenticatedCipher = outcome.authenticatedCipher
                                    if (authenticatedCipher == null) {
                                        step = ChangeSecurityStep.Error("No authenticated cipher")
                                    } else {
                                        controller.applyNewSecurity(
                                                authenticatedCipher,
                                                innerWrapped,
                                                selectedLevel,
                                                newPassphrase
                                        )
                                        onDone()
                                    }
                                }
                                is BiometricUnlockOutcome.Failure ->
                                        step = ChangeSecurityStep.Error(outcome.message)
                                is BiometricUnlockOutcome.Cancelled -> onCancel()
                            }
                        } catch (e: javax.crypto.AEADBadTagException) {
                            step = ChangeSecurityStep.Error("Incorrect passphrase")
                        } catch (e: Exception) {
                            step = ChangeSecurityStep.Error(e.message ?: "Unknown error")
                        }
                    }
                }
                is ChangeSecurityStep.Error -> {
                    Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(current.message, color = MaterialTheme.colorScheme.error)
                        Button(onClick = onCancel) { Text("Cancel") }
                    }
                }
            }
        }
    }
}