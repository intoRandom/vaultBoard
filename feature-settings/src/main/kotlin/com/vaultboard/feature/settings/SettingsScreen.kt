package com.vaultboard.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.privacy.PrivacySettings
import com.vaultboard.coresession.ui.label
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.CheckboxRow
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton

@Composable
fun SettingsScreen(session: SessionComponents, entryController: EntryController) {
    val level = session.sessionVault.currentLevel ?: SecurityLevel.LOW
    var showLockTimes by remember { mutableStateOf(false) }
    var showChangeSecurity by remember { mutableStateOf(false) }
    var showAlerts by remember { mutableStateOf(false) }

    if (showChangeSecurity) {
        ChangeSecurityScreen(
            controller = remember { session.newSecurityController() },
            currentLevel = level,
            entryController = entryController,
            onCancel = { showChangeSecurity = false },
            onDone = { showChangeSecurity = false }
        )
        return
    }

    if (showLockTimes) {
        LockTimesScreen(session, level, entryController, onClose = { showLockTimes = false })
        return
    }

    if (showAlerts) {
        AlertsScreen(session.riskMonitor, level, entryController, onBack = { showAlerts = false })
        return
    }

    MenuScreen(
        title = stringResource(R.string.settings_title),
        blocks = listOf(
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_current_level, stringResource(level.label())))
                    DescriptionText(stringResource(R.string.settings_security_description))
                    PrimaryButton(stringResource(R.string.security_title), onClick = { showChangeSecurity = true })
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.alerts_title), style = MaterialTheme.typography.titleMedium)
                    DescriptionText(stringResource(R.string.alerts_settings_description))
                    PrimaryButton(stringResource(R.string.alerts_open), onClick = { showAlerts = true })
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.lock_times_title), style = MaterialTheme.typography.titleMedium)
                    DescriptionText(stringResource(R.string.lock_times_description))
                    PrimaryButton(stringResource(R.string.lock_times_change), onClick = { showLockTimes = true })
                }
            },
            { PrivacySection(session.privacySettings) }
        )
    )
}

@Composable
private fun PrivacySection(privacySettings: PrivacySettings) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<Int?>(null) }
    val strictCapture by privacySettings.strictKeyboardCapture.collectAsState(initial = null)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.privacy_title), style = MaterialTheme.typography.titleMedium)
        CheckboxRow(
            text = stringResource(R.string.privacy_strict_capture),
            checked = strictCapture == true,
            onCheckedChange = { enabled ->
                error = null
                scope.launchCatching(onError = { error = it.userMessage() }) {
                    privacySettings.setStrictKeyboardCapture(enabled)
                }
            },
            enabled = strictCapture != null // still reading the stored value
        )
        DescriptionText(stringResource(R.string.privacy_strict_capture_description))
        error?.let { ErrorText(stringResource(it)) }
    }
}
