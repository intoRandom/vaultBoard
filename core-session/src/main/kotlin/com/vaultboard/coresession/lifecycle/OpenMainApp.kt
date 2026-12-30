// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/OpenMainApp.kt

package com.vaultboard.coresession.lifecycle

import android.content.Context
import android.content.Intent

/** Opens the Main App from another vaultBoard screen, without depending on its class. */
fun Context.openMainApp() {
    packageManager.getLaunchIntentForPackage(packageName)
        ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
