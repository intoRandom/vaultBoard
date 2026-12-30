// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/VaultDestination.kt

package com.vaultboard.feature.vault

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.VaultSender
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coreui.navigation.MainDestination

const val VAULT_DESTINATION_ID = "vault"

/** [requestedSender]: whose saved items to show when the view opens; null = everything. */
fun vaultDestination(
    session: SessionComponents,
    entryController: EntryController,
    requestedSender: () -> VaultSender?
) = MainDestination(id = VAULT_DESTINATION_ID, label = R.string.vault_title, icon = Icons.Filled.Lock) {
    val context = LocalContext.current
    VaultScreen(
        level = session.sessionVault.currentLevel ?: SecurityLevel.LOW,
        entryController = entryController,
        controller = remember { VaultController(context, session.secureDataAccess) },
        requestedSender = requestedSender()
    )
}
