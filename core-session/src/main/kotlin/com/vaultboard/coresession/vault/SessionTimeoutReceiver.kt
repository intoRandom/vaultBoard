// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionTimeoutReceiver.kt

package com.vaultboard.coresession.vault

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vaultboard.coresession.sessionComponents

class SessionTimeoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // It may have fired just before the period was renewed: it only counts if it really expired.
        context.sessionComponents.sessionGuard.expireIfDue()
    }
}
