package com.vaultboard.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.ui.label
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton

@Composable
fun SettingsScreen(
    entryController: EntryController,
    sessionVault: SessionVault
) {
    val context = LocalContext.current
    var showChangeSecurity by remember { mutableStateOf(false) }

    if (showChangeSecurity) {
        ChangeSecurityScreen(
            controller = remember { SecurityUpdateController(
                context.applicationContext,
                sessionVault,
                context.sessionComponents.secureDataAccess
            ) },
            currentLevel = sessionVault.currentLevel ?: SecurityLevel.LOW,
            entryController = entryController,
            onCancel = { showChangeSecurity = false },
            onDone = { showChangeSecurity = false }
        )
        return
    }

    MenuScreen(
        title = stringResource(R.string.settings_title),
        blocks = listOf(
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val level = sessionVault.currentLevel ?: SecurityLevel.LOW
                    Text(stringResource(R.string.settings_current_level, stringResource(level.label())))
                    DescriptionText(stringResource(R.string.settings_security_description))
                    PrimaryButton(stringResource(R.string.security_title), onClick = { showChangeSecurity = true })
                }
            }
        )
    )
}
