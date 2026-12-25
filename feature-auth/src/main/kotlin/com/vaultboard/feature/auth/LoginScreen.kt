// feature-auth/src/main/kotlin/com/vaultboard/feature/auth/LoginScreen.kt

package com.vaultboard.feature.auth

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.MenuScreen

private sealed class LoginStep {
    object Authenticating : LoginStep()
    data class Error(@param:StringRes val message: Int) : LoginStep()
}

@Composable
fun LoginScreen(
        level: SecurityLevel,
        /** null: se acaba de abrir la app. */
        lockReason: LockReason?,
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
                    title = stringResource(R.string.app_title),
                    description = stringResource(R.string.login_description),
                    blocks =
                            listOf({
                                SecurityAuthBlock(
                                        mode = AuthBlockMode.LOGIN,
                                        currentLevel = level,
                                        lockReason = lockReason,
                                        entryController = entryController,
                                        onReady = { result ->
                                            val cipher = result.authenticatedCipher
                                            val innerWrapped = result.currentInnerWrapped
                                            if (cipher == null || innerWrapped == null) {
                                                step = LoginStep.Error(R.string.error_generic)
                                            } else {
                                                scope.launchCatching(
                                                    onError = { step = LoginStep.Error(it.userMessage()) }
                                                ) {
                                                    val freshKey = entryController.completeUnlock(
                                                        level, cipher, innerWrapped, result.lockCount
                                                    )
                                                    try {
                                                        entryController.syncLevelAndLoadMainData(mainDataController, freshKey)
                                                    } finally {
                                                        freshKey?.fill(0)
                                                    }
                                                    onUnlocked()
                                                }
                                            }
                                        },
                                        onCancelled = { /* stay on the auth block, user can retry */
                                        }
                                )
                            })
            )
        }
        is LoginStep.Error -> {
            MenuScreen(
                    title = stringResource(R.string.app_title),
                    blocks = listOf({
                        ErrorBlock(
                                stringResource(current.message),
                                actionLabel = stringResource(R.string.action_retry),
                                onAction = { step = LoginStep.Authenticating }
                        )
                    })
            )
        }
    }
}
