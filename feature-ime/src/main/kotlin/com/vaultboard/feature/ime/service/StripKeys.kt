// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/StripKeys.kt

package com.vaultboard.feature.ime.service

import com.vaultboard.feature.cryptopanel.PendingInsertion

/** vaultBoard's buttons in the suggestion strip. None of them appears on our own screens. */
internal data class StripKeys(val panel: Boolean, val pasteEncrypted: Boolean) {

    companion object {
        /** [ownStep]: a file is being picked for vaultBoard; that app is not a host. */
        fun resolve(
            editorPackage: String?,
            ownPackage: String,
            pending: PendingInsertion.Pending?,
            ownStep: Boolean = false
        ): StripKeys {
            val isHost = editorPackage != null && editorPackage != ownPackage && !ownStep
            return StripKeys(
                panel = isHost,
                pasteEncrypted = isHost && pending?.hostPackage == editorPackage
            )
        }
    }
}
