// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelState.kt

package com.vaultboard.feature.cryptopanel

import com.vaultboard.coredomain.model.Contact

/** Estado del panel cripto tras la autenticación (definitions.md §7.2). */
sealed class CryptoPanelState {
    data class Init(val warning: WarningType) : CryptoPanelState()
    data class Reply(val contact: Contact, val plaintext: String) : CryptoPanelState()

    enum class WarningType {
        NONE,
        NO_MESSAGE,
        UNKNOWN_SENDER
    }
}
