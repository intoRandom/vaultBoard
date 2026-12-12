// feature-settings/src/main/kotlin/com/securekeyboard/feature/settings/ChangeSecurityScreen.kt

package com.securekeyboard.feature.settings

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen

import com.securekeyboard.coredomain.model.SecurityLevel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Transient state — cleared on dispose regardless of exit path (doc 4.5). */
private class ChangeSecurityFlowState {
    var newPassphrase: String? = null

    fun clear() {
        newPassphrase = null
    }
}

private sealed class ChangeSecurityStep {
    object SelectingLevel : ChangeSecurityStep()
    object Authorizing : ChangeSecurityStep()
    object Applying : ChangeSecurityStep()
    data class Error(val message: String) : ChangeSecurityStep()
}

@Composable
fun ChangeSecurityScreen(
    controller: SecurityUpdateController,
    currentLevel: SecurityLevel,
    entryController: EntryController,
    onCancel: () -> Unit,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val flowState = remember { ChangeSecurityFlowState() }
    var step by remember { mutableStateOf<ChangeSecurityStep>(ChangeSecurityStep.SelectingLevel) }
    var selectedLevel by remember { mutableStateOf(currentLevel) }

    MenuScreen(
        title = "Change security level",
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is ChangeSecurityStep.SelectingLevel -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Choose the new security level:")

                            val levels = listOf(
                                SecurityLevel.LOW to "Low: biometrics only to unlock.",
                                SecurityLevel.MEDIUM to "Medium: biometrics + passphrase once per session.",
                                SecurityLevel.HIGH to "High: biometrics + passphrase for every critical action."
                            )

                            levels.forEach { (level, description) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.selectable(
                                        selected = selectedLevel == level,
                                        onClick = { selectedLevel = level }
                                    )
                                ) {
                                    RadioButton(selected = selectedLevel == level, onClick = { selectedLevel = level })
                                    Text(description)
                                }
                            }

                            Button(onClick = { step = ChangeSecurityStep.Authorizing }) {
                                Text("Continue")
                            }
                        }
                    }

                    is ChangeSecurityStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CHANGE_SECURITY,
                            currentLevel = currentLevel,
                            newLevel = selectedLevel,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.newPassphrase = result.newPassphrase
                                step = ChangeSecurityStep.Applying
                                scope.launch {
                                    try {
                                        controller.applyNewSecurity(
                                            result.authenticatedCipher!!,
                                            result.currentInnerWrapped!!,
                                            selectedLevel,
                                            flowState.newPassphrase ?: ""
                                        )
                                        flowState.clear()
                                        onDone()
                                    } catch (e: Exception) {
                                        step = ChangeSecurityStep.Error(e.message ?: "Unknown error")
                                    }
                                }
                            },
                            onError = { message -> step = ChangeSecurityStep.Error(message) },
                            onCancelled = onCancel
                        )
                    }

                    is ChangeSecurityStep.Applying -> {
                        Text("Applying changes...")
                    }

                    is ChangeSecurityStep.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(current.message, color = MaterialTheme.colorScheme.error)
                            Button(onClick = onCancel) { Text("Cancel") }
                        }
                    }
                }
            }
        )
    )
}