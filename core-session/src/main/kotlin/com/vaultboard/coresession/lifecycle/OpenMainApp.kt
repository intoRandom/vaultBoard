// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/OpenMainApp.kt

package com.vaultboard.coresession.lifecycle

import android.content.Context
import android.content.Intent

/** Abre la Main App desde otra pantalla de vaultBoard, sin depender de su clase. */
fun Context.openMainApp() {
    packageManager.getLaunchIntentForPackage(packageName)
        ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
