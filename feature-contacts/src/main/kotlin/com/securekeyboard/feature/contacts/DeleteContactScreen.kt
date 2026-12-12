// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/DeleteContactScreen.kt

package com.securekeyboard.feature.contacts

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen

import com.securekeyboard.coredomain.model.SecurityLevel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.securekeyboard.coredomain.model.ContactSummary
import kotlinx.coroutines.launch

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
    data class Error(val message: String) : DeleteContactStep()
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
        title = "Delete contact",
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
                            onError = { message -> step = DeleteContactStep.Error(message) },
                            onCancelled = onCancel
                        )
                    }

                    is DeleteContactStep.Ready -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("This will permanently delete this contact and its encryption state. This cannot be undone.")
                            Text("Contact: ${contact.name}", style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = {
                                    step = DeleteContactStep.Deleting
                                    scope.launch {
                                        try {
                                            mainDataController.deleteContact(
                                                contactId = contact.id,
                                                freshDbKeyForHigh = flowState.freshDbKey
                                            )
                                            flowState.clear()
                                            onFinished()
                                        } catch (e: Exception) {
                                            step = DeleteContactStep.Error(e.message ?: "Unknown error")
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            ) { Text("Delete contact") }
                        }
                    }

                    is DeleteContactStep.Deleting -> {
                        Text("Deleting...")
                    }

                    is DeleteContactStep.Error -> {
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