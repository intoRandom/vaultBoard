// feature-settings/src/main/kotlin/com/securekeyboard/feature/settings/SettingsDestinations.kt

package com.securekeyboard.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import com.securekeyboard.coresession.SessionComponents
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coreui.navigation.MainDestination

fun settingsDestination(session: SessionComponents, entryController: EntryController) =
    MainDestination(id = "settings", label = "Settings", icon = Icons.Filled.Settings) {
        SettingsScreen(entryController = entryController, sessionVault = session.sessionVault)
    }

fun aboutDestination(versionName: String) =
    MainDestination(id = "about", label = "About", icon = Icons.Filled.Info) {
        AboutScreen(versionName = versionName)
    }
