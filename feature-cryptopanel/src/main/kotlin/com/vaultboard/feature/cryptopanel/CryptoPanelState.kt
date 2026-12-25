// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelState.kt

package com.vaultboard.feature.cryptopanel

import com.vaultboard.coredomain.model.Contact

/** Estado del panel cripto tras la autenticación (definitions.md §7.2). */
sealed class CryptoPanelState {
    /** Escribir un mensaje; [notice] explica por qué no se abrió el que estaba copiado. */
    data class Init(val notice: Notice? = null) : CryptoPanelState()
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
