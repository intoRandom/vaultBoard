// core-session/src/main/kotlin/com/vaultboard/coresession/ui/AlertTexts.kt

package com.vaultboard.coresession.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vaultboard.corei18n.R
import com.vaultboard.coreids.Risk
import com.vaultboard.coreids.RiskType

@Composable
fun Risk.title(): String {
    val title = stringResource(type.title())
    return if (label.isEmpty()) title else stringResource(R.string.alert_title_labeled, title, label)
}

@Composable
fun Risk.description(): String = stringResource(type.description())

@StringRes
private fun RiskType.title(): Int = when (this) {
    RiskType.ROOT -> R.string.alert_root
    RiskType.TAMPERING -> R.string.alert_tampering
    RiskType.DEBUGGER -> R.string.alert_debugger
    RiskType.SIGNATURE -> R.string.alert_signature
    RiskType.EMULATOR -> R.string.alert_emulator
    RiskType.ACCESSIBILITY -> R.string.alert_accessibility
}

@StringRes
private fun RiskType.description(): Int = when (this) {
    RiskType.ROOT -> R.string.alert_root_description
    RiskType.TAMPERING -> R.string.alert_tampering_description
    RiskType.DEBUGGER -> R.string.alert_debugger_description
    RiskType.SIGNATURE -> R.string.alert_signature_description
    RiskType.EMULATOR -> R.string.alert_emulator_description
    RiskType.ACCESSIBILITY -> R.string.alert_accessibility_description
}
