// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelState.kt

package com.vaultboard.feature.cryptopanel

import com.vaultboard.coredomain.model.Contact

/** State of the crypto panel after authentication (docs/design.md §7.2). */
sealed class CryptoPanelState {
    /**
     * Writing a message; [notice] explains why the copied one was not opened. [waitingContactIds]: contacts
     * that cannot be written to yet, because their first message is missing.
     */
    data class Init(val notice: Notice? = null, val waitingContactIds: Set<Long> = emptySet()) : CryptoPanelState()
    data class Reply(val contact: Contact, val plaintext: String) : CryptoPanelState()

    sealed class Notice {
        data class Own(val contactName: String) : Notice()
        data class AlreadyRead(val contactName: String) : Notice()
        data class OutOfSync(val contactName: String) : Notice()
        data class Altered(val contactName: String) : Notice()
        data object UnsupportedVersion : Notice()
        data object UnknownSender : Notice()
    }
}
