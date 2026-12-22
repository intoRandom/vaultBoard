// core-session/src/main/kotlin/com/vaultboard/coresession/ui/SecurityLevelSelector.kt

package com.vaultboard.coresession.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.OptionSelector
import com.vaultboard.coreui.components.SelectorOption

/** Selector de nivel compartido por el wizard y el cambio de seguridad. */
@Composable
fun SecurityLevelSelector(
    selected: SecurityLevel?,
    onSelected: (SecurityLevel) -> Unit,
    error: String? = null,
    enabled: Boolean = true
) {
    val options = SecurityLevel.entries.map { level ->
        val description = when (level) {
            SecurityLevel.LOW -> R.string.level_low_description
            SecurityLevel.MEDIUM -> R.string.level_medium_description
            SecurityLevel.HIGH -> R.string.level_high_description
        }
        SelectorOption(level, stringResource(level.label()), stringResource(description))
    }
    OptionSelector(options, selected, onSelected, error, enabled)
}
