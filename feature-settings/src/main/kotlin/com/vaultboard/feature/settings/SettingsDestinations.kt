// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/SettingsDestinations.kt

package com.vaultboard.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coreui.navigation.MainDestination

fun settingsDestination(session: SessionComponents, entryController: EntryController) =
    MainDestination(id = "settings", label = R.string.settings_title, icon = Icons.Filled.Settings) {
        SettingsScreen(entryController = entryController, sessionVault = session.sessionVault, privacySettings = session.privacySettings)
    }

fun aboutDestination(versionName: String) =
    MainDestination(id = "about", label = R.string.about_title, icon = Icons.Filled.Info) {
        AboutScreen(versionName = versionName)
    }
