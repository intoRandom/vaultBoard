// core-session/src/main/kotlin/com/vaultboard/coresession/ui/ConfirmAction.kt

package com.vaultboard.coresession.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton

private enum class ConfirmStep { WARNING, AUTHORIZING, RUNNING }

/**
 * Único recorrido de lo que se confirma antes de hacerse (definitions.md §5.5): aviso → botón →
 * autenticación → [action]. Un fallo vuelve al aviso con el motivo.
 *
 * [action] recibe la key de High (null en Low y Medium), que se borra al salir de aquí, y debe llevar a
 * otra pantalla cuando termina.
 */
@Composable
fun ConfirmAction(
    title: String,
    warning: String,
    destructive: Boolean,
    level: SecurityLevel,
    entryController: EntryController,
    onCancel: () -> Unit,
    /** Sobre qué se actúa, si el aviso no lo dice. */
    subject: String? = null,
    /** Mensaje de un fallo; por defecto, el general. */
    @StringRes failureMessage: Int? = null,
    action: suspend (keyForHigh: ByteArray?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val highKey = rememberHighKey()
    var step by remember { mutableStateOf(ConfirmStep.WARNING) }
    var error by remember { mutableStateOf<Int?>(null) }

    MenuScreen(
        title = title,
        description = warning,
        onBack = onCancel.takeIf { step != ConfirmStep.RUNNING },
        blocks = listOf {
            when (step) {
                ConfirmStep.WARNING -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    subject?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                    error?.let { ErrorText(stringResource(it)) }
                    val confirm = {
                        error = null
                        step = ConfirmStep.AUTHORIZING
                    }
                    if (destructive) DestructiveButton(title, onClick = confirm)
                    else PrimaryButton(title, onClick = confirm)
                    SecondaryButton(stringResource(R.string.action_cancel), onClick = onCancel)
                }

                ConfirmStep.AUTHORIZING -> SecurityAuthBlock(
                    mode = AuthBlockMode.CRITICAL_ACTION,
                    currentLevel = level,
                    entryController = entryController,
                    onReady = { result ->
                        highKey.replace(result.freshDbKey)
                        step = ConfirmStep.RUNNING
                        scope.launchCatching(onError = {
                            highKey.clear()
                            error = failureMessage ?: it.userMessage()
                            step = ConfirmStep.WARNING
                        }) { action(highKey.value) }
                    },
                    onCancelled = { step = ConfirmStep.WARNING }
                )

                ConfirmStep.RUNNING -> LoadingBlock(stringResource(R.string.loading))
            }
        }
    )
}
