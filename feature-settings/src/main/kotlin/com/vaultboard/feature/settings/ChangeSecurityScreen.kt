// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/ChangeSecurityScreen.kt

package com.vaultboard.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.auth.SecurityController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.AuthBlockResult
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.SecurityLevelSelector
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.CheckboxRow
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen

private sealed class ChangeSecurityStep {
    object Editing : ChangeSecurityStep()
    object Applying : ChangeSecurityStep()
    data class Error(@param:StringRes val message: Int) : ChangeSecurityStep()
}

/** Changes the level, the passphrase or both in a single step. [SecurityChange] decides what is requested. */
@Composable
fun ChangeSecurityScreen(
    controller: SecurityController,
    currentLevel: SecurityLevel,
    entryController: EntryController,
    onCancel: () -> Unit,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<ChangeSecurityStep>(ChangeSecurityStep.Editing) }
    var selectedLevel by remember { mutableStateOf(currentLevel) }
    var newPassphraseChecked by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }

    val change = SecurityChange(currentLevel, selectedLevel, newPassphraseChecked)

    fun applyChange(result: AuthBlockResult.Ready) {
        step = ChangeSecurityStep.Applying
        scope.launchCatching(onError = { step = ChangeSecurityStep.Error(it.userMessage()) }) {
            controller.change(
                requireNotNull(result.authenticatedCipher),
                requireNotNull(result.currentInnerWrapped),
                result.currentPassphrase,
                change.target,
                change.resultingPassphrase(result.currentPassphrase, result.newPassphrase)
            )
            onDone()
        }
    }

    MenuScreen(
        title = stringResource(R.string.security_title),
        description = stringResource(R.string.security_description),
        onBack = onCancel,
        blocks = listOf(
            {
                when (val current = step) {
                    is ChangeSecurityStep.Editing -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            SecurityLevelSelector(
                                selected = selectedLevel,
                                onSelected = { selectedLevel = it },
                                error = if (attempted && !change.hasChanges) {
                                    stringResource(
                                        if (change.offersNewPassphrase) R.string.security_nothing_to_change
                                        else R.string.security_nothing_to_change_low
                                    )
                                } else null,
                                enabled = !processing
                            )
                            if (change.offersNewPassphrase) {
                                CheckboxRow(
                                    text = stringResource(R.string.security_use_new_passphrase),
                                    checked = newPassphraseChecked,
                                    onCheckedChange = { newPassphraseChecked = it },
                                    enabled = !processing
                                )
                            }
                            SecurityAuthBlock(
                                mode = AuthBlockMode.CHANGE_SECURITY,
                                currentLevel = currentLevel,
                                askNewPassphrase = change.asksNewPassphrase,
                                entryController = entryController,
                                beforeSubmit = {
                                    attempted = true
                                    change.hasChanges
                                },
                                onProcessing = { processing = it },
                                onReady = ::applyChange,
                                onCancelled = {}
                            )
                        }
                    }

                    is ChangeSecurityStep.Applying -> LoadingBlock(stringResource(R.string.security_applying))

                    is ChangeSecurityStep.Error -> ErrorBlock(
                        stringResource(current.message),
                        actionLabel = stringResource(R.string.action_cancel),
                        onAction = onCancel
                    )
                }
            }
        )
    )
}
