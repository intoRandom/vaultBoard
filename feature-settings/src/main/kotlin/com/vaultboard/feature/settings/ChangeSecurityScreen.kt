// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/ChangeSecurityScreen.kt

package com.vaultboard.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.SecurityLevelSelector
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton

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
        description = "Choose a level. Keep the current one to change only the passphrase. You will need to unlock again afterwards.",
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is ChangeSecurityStep.SelectingLevel -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            SecurityLevelSelector(selected = selectedLevel, onSelected = { selectedLevel = it })
                            PrimaryButton("Continue", onClick = { step = ChangeSecurityStep.Authorizing })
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
                                scope.launchCatching(
                                    onError = { step = ChangeSecurityStep.Error(it.message ?: "Unknown error") }
                                ) {
                                    controller.applyNewSecurity(
                                        result.authenticatedCipher!!,
                                        result.currentInnerWrapped!!,
                                        selectedLevel,
                                        flowState.newPassphrase ?: ""
                                    )
                                    flowState.clear()
                                    onDone()
                                }
                            },
                            onError = { message -> step = ChangeSecurityStep.Error(message) },
                            onCancelled = onCancel
                        )
                    }

                    is ChangeSecurityStep.Applying -> {
                        LoadingBlock("Applying changes...")
                    }

                    is ChangeSecurityStep.Error -> {
                        ErrorBlock(current.message, actionLabel = "Cancel", onAction = onCancel)
                    }
                }
            }
        )
    )
}
