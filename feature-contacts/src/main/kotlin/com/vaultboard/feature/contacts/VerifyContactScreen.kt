// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/VerifyContactScreen.kt

package com.vaultboard.feature.contacts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton

private const val GROUPS_PER_LINE = 3

private sealed class VerifyContactStep {
    object Authorizing : VerifyContactStep()
    object Loading : VerifyContactStep()
    data class Comparing(val code: List<String>) : VerifyContactStep()
    object Mismatch : VerifyContactStep()
    data class Error(@param:StringRes val message: Int) : VerifyContactStep()
}

/**
 * Shows the code to compare it out loud. The app cannot know whether it matches the one on the other
 * phone: the user is the one who confirms it.
 */
@Composable
fun VerifyContactScreen(
    contact: ContactSummary,
    level: SecurityLevel,
    entryController: EntryController,
    verificationController: ContactVerificationController,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val highKey = rememberHighKey()
    var step by remember { mutableStateOf<VerifyContactStep>(VerifyContactStep.Authorizing) }

    fun launchStep(block: suspend () -> Unit) {
        step = VerifyContactStep.Loading
        scope.launchCatching(onError = { step = VerifyContactStep.Error(it.userMessage()) }) { block() }
    }

    fun saveVerified(verified: Boolean, onSaved: () -> Unit) = launchStep {
        verificationController.setVerified(contact.id, verified, highKey.value)
        highKey.clear()
        onSaved()
    }

    MenuScreen(
        title = stringResource(R.string.verify_title),
        onBack = onClose,
        blocks = listOf(
            {
                when (val current = step) {
                    is VerifyContactStep.Authorizing -> SecurityAuthBlock(
                        mode = AuthBlockMode.CRITICAL_ACTION,
                        currentLevel = level,
                        entryController = entryController,
                        onReady = { result ->
                            highKey.replace(result.freshDbKey)
                            launchStep {
                                val code = verificationController.safetyNumber(contact.id, highKey.value)
                                step = VerifyContactStep.Comparing(code)
                            }
                        },
                        onCancelled = onClose
                    )

                    is VerifyContactStep.Loading -> LoadingBlock(stringResource(R.string.loading))

                    is VerifyContactStep.Comparing -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            stringResource(R.string.contact_labeled, contact.name),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (contact.verified) Text(stringResource(R.string.verify_already))
                        DescriptionText(stringResource(R.string.verify_description, contact.name))
                        SafetyCode(current.code)
                        DescriptionText(stringResource(R.string.verify_both_phones))
                        if (contact.verified) {
                            PrimaryButton(stringResource(R.string.action_done), onClick = onClose)
                            SecondaryButton(
                                stringResource(R.string.verify_remove),
                                onClick = { saveVerified(false, onSaved = onClose) }
                            )
                        } else {
                            PrimaryButton(
                                stringResource(R.string.verify_matches),
                                onClick = { saveVerified(true, onSaved = onClose) }
                            )
                        }
                        SecondaryButton(
                            stringResource(R.string.verify_does_not_match),
                            onClick = { saveVerified(false) { step = VerifyContactStep.Mismatch } }
                        )
                    }

                    is VerifyContactStep.Mismatch -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ErrorText(stringResource(R.string.verify_mismatch, contact.name))
                        DestructiveButton(stringResource(R.string.contact_delete), onClick = onDelete)
                        SecondaryButton(stringResource(R.string.action_close), onClick = onClose)
                    }

                    is VerifyContactStep.Error -> ErrorBlock(
                        stringResource(current.message),
                        actionLabel = stringResource(R.string.action_cancel),
                        onAction = onClose
                    )
                }
            }
        )
    )
}

@Composable
private fun SafetyCode(groups: List<String>) {
    Text(
        groups.chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") },
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleLarge,
        fontFamily = FontFamily.Monospace,
        textAlign = TextAlign.Center
    )
}
