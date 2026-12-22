// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanel.kt

package com.vaultboard.feature.cryptopanel

import android.content.Context
import android.content.Intent

/**
 * Conector entre el panel y cualquier teclado (definitions.md §7.1). El teclado solo necesita un
 * botón que llame a [open] y revisar [pendingInsertion] cuando la app de origen recupera el campo.
 */
object CryptoPanel {

    val pendingInsertion = PendingInsertion()

    /** El panel está en pantalla: la sesión la gobierna él, no el teclado. */
    @Volatile
    var isOpen = false
        internal set

    fun open(context: Context, hostPackage: String) {
        context.startActivity(
            Intent(context, CryptoPanelActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(CryptoPanelActivity.EXTRA_HOST_PACKAGE, hostPackage)
        )
    }
}
