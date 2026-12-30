// core-session/src/main/kotlin/com/vaultboard/coresession/ui/RiskGate.kt

package com.vaultboard.coresession.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vaultboard.corei18n.R
import com.vaultboard.coreids.Alert
import com.vaultboard.corekeystore.BiometricUnlockResult
import com.vaultboard.coresession.auth.BiometricGateChannel
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.PrimaryButton

/**
 * Scans before showing [content] (definitions.md §11). When unlocking or setting up, alerts are
 * confirmed with the fingerprint. With the session already open, an alert the user has not
 * seen closes it: the next unlock will show it.
 */
@Composable
internal fun RiskGate(mode: AuthBlockMode, content: @Composable () -> Unit) {
    val session = LocalContext.current.sessionComponents
    val entering = mode == AuthBlockMode.LOGIN || mode == AuthBlockMode.SETUP_NEW
    var allowed by remember { mutableStateOf(false) }
    var alerts by remember { mutableStateOf(emptyList<Alert>()) }

    LaunchedEffect(Unit) {
        when {
            entering -> {
                alerts = session.riskMonitor.scanForUnlock()
                allowed = alerts.isEmpty()
            }
            session.riskMonitor.hasUnseenAlerts() -> session.sessionVault.invalidate(LockReason.NEW_ALERT)
            else -> allowed = true
        }
    }

    when {
        allowed -> content()
        alerts.isEmpty() -> LoadingBlock(stringResource(R.string.alerts_checking))
        else -> RiskWarning(alerts, onConfirmed = {
            session.riskMonitor.accept(alerts)
            allowed = true
        })
    }
}

/**
 * Confirmed with the fingerprint or phone PIN: an accessibility service, which may be what was detected, can
 * read this screen and press its buttons, but not answer the system prompt. That prompt repeats what was
 * detected, so that nobody mistakes it for the normal unlock.
 */
@Composable
private fun RiskWarning(alerts: List<Alert>, onConfirmed: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val prompt = BiometricGateChannel.Text(
        title = stringResource(R.string.alerts_prompt_title),
        description = stringResource(R.string.alerts_prompt_description, alerts.map { it.risk.title() }.joinToString("\n"))
    )

    fun confirm() {
        // Another app could press the button: the prompt must not appear over it.
        if (confirming || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        confirming = true
        error = null
        scope.launchCatching(onError = {
            error = resources.getString(it.userMessage())
            confirming = false
        }) {
            when (val result = BiometricGateChannel.request(context, cipher = null, text = prompt)) {
                is BiometricUnlockResult.Success -> onConfirmed()
                is BiometricUnlockResult.Failure -> error = result.message ?: resources.getString(R.string.error_generic)
                is BiometricUnlockResult.Cancelled -> Unit
            }
            confirming = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.alerts_found), style = MaterialTheme.typography.titleMedium)
        alerts.forEach { ItemCard(title = it.risk.title(), description = it.risk.description()) }
        DescriptionText(stringResource(R.string.alerts_instructions))
        error?.let { ErrorText(it) }
        if (confirming) LoadingBlock(stringResource(R.string.auth_verifying))
        else PrimaryButton(stringResource(R.string.action_continue), onClick = ::confirm)
    }
}
