// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/StripKeys.kt

package com.vaultboard.feature.ime.service

import com.vaultboard.feature.cryptopanel.PendingInsertion

/** Botones de vaultBoard en la franja de sugerencias. Ninguno aparece en las pantallas propias. */
internal data class StripKeys(val panel: Boolean, val pasteEncrypted: Boolean) {

    companion object {
        /** [ownStep]: se está eligiendo un archivo para vaultBoard; esa app no es un host. */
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
