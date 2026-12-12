// feature-auth/src/main/kotlin/com/securekeyboard/feature/auth/LoginScreen.kt

package com.securekeyboard.feature.auth

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coresession.vault.SessionVault
import com.securekeyboard.coreui.components.MenuScreen

import com.securekeyboard.coredomain.model.SecurityLevel

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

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
                                                val freshKey = entryController.completeUnlock(level, cipher, innerWrapped)
                                                scope.launch {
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
                    blocks =
                            listOf(
                                    {
                                        Text(
                                                current.message,
                                                color = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    {
                                        Button(onClick = { step = LoginStep.Authenticating }) {
                                            Text("Retry")
                                        }
                                    }
                            )
            )
        }
    }
}
