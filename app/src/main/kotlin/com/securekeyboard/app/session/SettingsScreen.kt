package com.securekeyboard.app.session

import com.securekeyboard.coredomain.model.SecurityLevel

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.securekeyboard.app.ui.components.MenuScreen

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
                (context.applicationContext as SecureKeyboardApplication).secureDataAccess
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