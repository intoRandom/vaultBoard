// app/src/main/kotlin/com/securekeyboard/app/session/SessionTimeoutReceiver.kt

package com.securekeyboard.app.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class SessionTimeoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SecureKeyboardApplication
        app.sessionVault.invalidate()
    }
}
