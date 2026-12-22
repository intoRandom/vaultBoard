// core-session/src/main/kotlin/com/vaultboard/coresession/ui/SecurityLevelSelector.kt

package com.vaultboard.coresession.ui

import androidx.compose.runtime.Composable
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coreui.components.OptionSelector
import com.vaultboard.coreui.components.SelectorOption

private val LEVEL_OPTIONS = listOf(
    SelectorOption(SecurityLevel.LOW, "Low", "Biometrics only to unlock."),
    SelectorOption(SecurityLevel.MEDIUM, "Medium", "Biometrics + passphrase once per session."),
    SelectorOption(SecurityLevel.HIGH, "High", "Biometrics + passphrase for every critical action.")
)

/** Selector de nivel compartido por el wizard y el cambio de seguridad. */
@Composable
fun SecurityLevelSelector(selected: SecurityLevel?, onSelected: (SecurityLevel) -> Unit, error: String? = null) =
    OptionSelector(LEVEL_OPTIONS, selected, onSelected, error)
