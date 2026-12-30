// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/LockTimesScreen.kt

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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.durationText
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.LockTime
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SelectField

/** Saving requires authentication: extending a time reduces protection. */
@Composable
internal fun LockTimesScreen(
    session: SessionComponents,
    level: SecurityLevel,
    entryController: EntryController,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var selected by remember { mutableStateOf(session.lockTimes.current.value) }
    var authorizing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    MenuScreen(
        title = stringResource(R.string.lock_times_title),
        description = stringResource(R.string.lock_times_description),
        onBack = onClose,
        blocks = listOf {
            if (authorizing) {
                SecurityAuthBlock(
                    mode = AuthBlockMode.CRITICAL_ACTION,
                    currentLevel = level,
                    entryController = entryController,
                    onReady = { result ->
                        result.freshDbKey?.fill(0) // they are not in the DB
                        scope.launchCatching(onError = {
                            error = it.userMessage()
                            authorizing = false
                        }) {
                            session.lockTimes.save(selected)
                            session.sessionGuard.resetTimer()
                            onClose()
                        }
                    },
                    onCancelled = { authorizing = false }
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LockTime.entries.forEach { time ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SelectField(
                                label = stringResource(time.label()),
                                options = time.options,
                                selected = selected.getValue(time),
                                optionLabel = resources::durationText,
                                onSelected = { selected = selected + (time to it) }
                            )
                            DescriptionText(stringResource(time.description()))
                        }
                    }
                    error?.let { ErrorText(stringResource(it)) }
                    PrimaryButton(stringResource(R.string.action_save), onClick = {
                        error = null
                        if (selected == session.lockTimes.current.value) onClose() else authorizing = true
                    })
                }
            }
        }
    )
}

@StringRes
private fun LockTime.label(): Int = when (this) {
    LockTime.INACTIVITY -> R.string.lock_time_inactivity
    LockTime.KEYBOARD_SESSION -> R.string.lock_time_keyboard
    LockTime.PICKER -> R.string.lock_time_picker
}

@StringRes
private fun LockTime.description(): Int = when (this) {
    LockTime.INACTIVITY -> R.string.lock_time_inactivity_description
    LockTime.KEYBOARD_SESSION -> R.string.lock_time_keyboard_description
    LockTime.PICKER -> R.string.lock_time_picker_description
}
