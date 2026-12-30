// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanel.kt

package com.vaultboard.feature.cryptopanel

import android.content.Context
import android.content.Intent

/**
 * Connector between the panel and any keyboard (docs/design.md §7.1). The keyboard only needs a
 * button that calls [open] and to check [pendingInsertion] when the source app gets the field back.
 */
object CryptoPanel {

    val pendingInsertion = PendingInsertion()

    /** The panel is on screen: it governs the session, not the keyboard. */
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
