// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/DeleteContactScreen.kt

package com.vaultboard.feature.contacts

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
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.SecondaryButton

/** Transient state for this flow — cleared on dispose regardless of exit path (doc 4.5). */
private class DeleteContactFlowState {
    var freshDbKey: ByteArray? = null

    fun clear() {
        freshDbKey?.fill(0)
        freshDbKey = null
    }
}

private sealed class DeleteContactStep {
    object Authorizing : DeleteContactStep()
    object Ready : DeleteContactStep()
    object Deleting : DeleteContactStep()
    data class Error(@param:StringRes val message: Int) : DeleteContactStep()
}

@Composable
fun DeleteContactScreen(
    contact: ContactSummary,
    level: SecurityLevel,
    entryController: EntryController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val flowState = remember { DeleteContactFlowState() }
    var step by remember { mutableStateOf<DeleteContactStep>(DeleteContactStep.Authorizing) }

    MenuScreen(
        title = stringResource(R.string.contact_delete),
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is DeleteContactStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                step = DeleteContactStep.Ready
                            },
                            onCancelled = onCancel
                        )
                    }

                    is DeleteContactStep.Ready -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(stringResource(R.string.contact_delete_warning))
                            Text(stringResource(R.string.contact_labeled, contact.name), style = MaterialTheme.typography.titleMedium)
                            DestructiveButton(stringResource(R.string.contact_delete), onClick = {
                                step = DeleteContactStep.Deleting
                                scope.launchCatching(
                                    onError = { step = DeleteContactStep.Error(it.userMessage()) }
                                ) {
                                    mainDataController.deleteContact(
                                        contactId = contact.id,
                                        freshDbKeyForHigh = flowState.freshDbKey
                                    )
                                    flowState.clear()
                                    onFinished()
                                }
                            })
                            SecondaryButton(stringResource(R.string.action_cancel), onClick = onCancel)
                        }
                    }

                    is DeleteContactStep.Deleting -> {
                        LoadingBlock(stringResource(R.string.contact_deleting))
                    }

                    is DeleteContactStep.Error -> {
                        ErrorBlock(stringResource(current.message), actionLabel = stringResource(R.string.action_cancel), onAction = onCancel)
                    }
                }
            }
        )
    )
}
