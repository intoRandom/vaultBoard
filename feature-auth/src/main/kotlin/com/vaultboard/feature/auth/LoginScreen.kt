// feature-auth/src/main/kotlin/com/vaultboard/feature/auth/LoginScreen.kt

package com.vaultboard.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.MenuScreen

private sealed class LoginStep {
    object Authenticating : LoginStep()
    data class Error(val message: String) : LoginStep()
}

@Composable
fun LoginScreen(
        level: SecurityLevel,
        entryController: EntryController,
        mainDataController: MainDataController,
        sessionVault: SessionVault,
        onUnlocked: () -> Unit
) {
    var step by remember { mutableStateOf<LoginStep>(LoginStep.Authenticating) }
    val scope = rememberCoroutineScope()

    when (val current = step) {
        is LoginStep.Authenticating -> {
            MenuScreen(
                    title = "vaultBoard",
                    description = "Unlock to see your contacts and settings.",
                    blocks =
                            listOf({
                                SecurityAuthBlock(
                                        mode = AuthBlockMode.LOGIN,
                                        currentLevel = level,
                                        entryController = entryController,
                                        onReady = { result ->
                                            val cipher = result.authenticatedCipher
                                            val innerWrapped = result.currentInnerWrapped
                                            if (cipher == null || innerWrapped == null) {
                                                step = LoginStep.Error("No authenticated cipher")
                                            } else {
                                                scope.launchCatching(
                                                    onError = { step = LoginStep.Error(it.message ?: "Unknown error") }
                                                ) {
                                                    val freshKey = entryController.completeUnlock(level, cipher, innerWrapped)
                                                    try {
                                                        entryController.syncLevelAndLoadMainData(mainDataController, freshKey)
                                                    } finally {
                                                        freshKey?.fill(0)
                                                    }
                                                    onUnlocked()
                                                }
                                            }
                                        },
                                        onError = { message -> step = LoginStep.Error(message) },
                                        onCancelled = { /* stay on the auth block, user can retry */
                                        }
                                )
                            })
            )
        }
        is LoginStep.Error -> {
            MenuScreen(
                    title = "vaultBoard",
                    blocks = listOf({
                        ErrorBlock(
                                current.message,
                                actionLabel = "Retry",
                                onAction = { step = LoginStep.Authenticating }
                        )
                    })
            )
        }
    }
}
