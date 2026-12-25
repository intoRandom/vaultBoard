// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionTimeoutReceiver.kt

package com.vaultboard.coresession.vault

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vaultboard.coresession.sessionComponents

class SessionTimeoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Pudo salir justo antes de renovarse el plazo: solo cuenta si de verdad venció.
        context.sessionComponents.sessionGuard.expireIfDue()
    }
}
