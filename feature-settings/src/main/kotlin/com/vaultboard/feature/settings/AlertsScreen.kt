// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/AlertsScreen.kt

package com.vaultboard.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.vaultboard.coreids.Alert
import com.vaultboard.coreids.RiskMonitor
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.ConfirmAction
import com.vaultboard.coresession.ui.dateTimeText
import com.vaultboard.coresession.ui.description
import com.vaultboard.coresession.ui.title
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.EmptyState
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SwitchRow

/**
 * Everything ever detected, with a switch per alert, and a manual scan. Muting requires
 * authentication, because it reduces protection; turning an alert back on does not.
 */
@Composable
internal fun AlertsScreen(
    riskMonitor: RiskMonitor,
    level: SecurityLevel,
    entryController: EntryController,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val alerts by riskMonitor.alerts.collectAsState(initial = null)
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    var turningOff by remember { mutableStateOf<Alert?>(null) }

    turningOff?.let { alert ->
        ConfirmAction(
            title = stringResource(R.string.alerts_turn_off),
            warning = stringResource(R.string.alerts_turn_off_warning),
            subject = alert.risk.title(),
            destructive = true,
            level = level,
            entryController = entryController,
            onCancel = { turningOff = null }
        ) {
            riskMonitor.setMuted(alert, muted = true)
            turningOff = null
        }
        return
    }

    MenuScreen(
        title = stringResource(R.string.alerts_title),
        description = stringResource(R.string.alerts_description),
        onBack = onBack,
        blocks = listOf(
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (scanning) {
                        LoadingBlock(stringResource(R.string.alerts_checking))
                    } else {
                        PrimaryButton(stringResource(R.string.alerts_scan), onClick = {
                            scanning = true
                            error = null
                            scope.launchCatching(onError = { error = it.userMessage(); scanning = false }) {
                                // The list is being viewed: whatever appears must not close the session.
                                riskMonitor.accept(riskMonitor.scan())
                                scanned = true
                                scanning = false
                            }
                        })
                        if (scanned) {
                            val found = alerts.orEmpty().count { it.active }
                            DescriptionText(
                                if (found == 0) stringResource(R.string.alerts_scan_clean)
                                else stringResource(R.string.alerts_scan_found, found)
                            )
                        }
                    }
                    error?.let { ErrorText(stringResource(it)) }
                }
            },
            {
                val list = alerts
                if (list != null && list.isEmpty()) EmptyState(stringResource(R.string.alerts_empty))
                list?.forEach { alert ->
                    SwitchRow(
                        title = alert.risk.title(),
                        description = "${alert.risk.description()}\n${alert.status()}",
                        checked = !alert.muted,
                        onCheckedChange = { enabled ->
                            error = null
                            if (!enabled) turningOff = alert
                            else scope.launchCatching(onError = { error = it.userMessage() }) {
                                riskMonitor.setMuted(alert, muted = false)
                            }
                        }
                    )
                }
            }
        )
    )
}

@Composable
private fun Alert.status(): String {
    val date = dateTimeText(lastSeen)
    return stringResource(if (active) R.string.alerts_active else R.string.alerts_inactive, date)
}
