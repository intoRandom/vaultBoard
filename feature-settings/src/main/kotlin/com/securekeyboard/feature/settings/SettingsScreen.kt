package com.securekeyboard.feature.settings

import com.securekeyboard.coresession.sessionComponents
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.vault.SessionVault
import com.securekeyboard.coreui.components.MenuScreen

import com.securekeyboard.coredomain.model.SecurityLevel

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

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
        title = "Settings",
        blocks = listOf(
            {
                Button(onClick = { showChangeSecurity = true }) {
                    Text("Change security level")
                }
            }
        )
    )
}