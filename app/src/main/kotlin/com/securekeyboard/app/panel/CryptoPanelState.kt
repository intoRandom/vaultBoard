// app/src/main/kotlin/com/securekeyboard/app/panel/CryptoPanelState.kt

package com.securekeyboard.app.panel

import com.securekeyboard.corestorage.entities.ContactEntity

sealed class CryptoPanelState {

    data class Init(val warning: WarningType) : CryptoPanelState()

    data class Reply(val contact: ContactEntity, val plaintext: String) : CryptoPanelState()

    enum class WarningType {
        NONE,
        NO_MESSAGE,
        UNKNOWN_SENDER
    }
}
