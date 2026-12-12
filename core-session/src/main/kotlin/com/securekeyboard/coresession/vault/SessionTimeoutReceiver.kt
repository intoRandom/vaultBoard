// core-session/src/main/kotlin/com/securekeyboard/coresession/vault/SessionTimeoutReceiver.kt

package com.securekeyboard.coresession.vault

import com.securekeyboard.coresession.sessionComponents

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class SessionTimeoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.sessionComponents.sessionVault.invalidate()
    }
}
