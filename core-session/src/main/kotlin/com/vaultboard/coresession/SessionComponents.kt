// core-session/src/main/kotlin/com/vaultboard/coresession/SessionComponents.kt

package com.vaultboard.coresession

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.vaultboard.coredomain.data.SecureStoreOpener
import com.vaultboard.coreids.RiskMonitor
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.coresession.privacy.PrivacySettings
import com.vaultboard.coresession.vault.SessionGuard
import com.vaultboard.coresession.vault.SessionVault

/**
 * Instancias de sesión compartidas por Main App e IME, una sola por proceso (definitions.md §4.4).
 * La crea el Application y la expone vía [SessionComponentsOwner]; ningún módulo depende del
 * Application concreto.
 */
class SessionComponents(context: Context, storeOpener: SecureStoreOpener, val riskMonitor: RiskMonitor) {

    private val appContext = context.applicationContext

    val sessionGuard = SessionGuard(appContext)
    val sessionVault = SessionVault(sessionGuard)
    val secureDataAccess = SecureDataAccess(sessionVault, storeOpener)
    val mainDataController = MainDataController(secureDataAccess)
    val privacySettings = PrivacySettings(appContext)

    fun newEntryController() = EntryController(appContext, sessionVault, secureDataAccess)

    /**
     * Bloqueo real de pantalla invalida la sesión sin importar qué frontend esté activo
     * (definitions.md §4.7). Se registra una vez, desde Application.onCreate. No se usa
     * ProcessLifecycleOwner: solo refleja Activities (no sirve para el IME, que es un Service) y
     * da falsos positivos con el show/finish de BiometricGateActivity.
     */
    fun registerScreenOffInvalidation() {
        appContext.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = sessionVault.invalidate()
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF)
        )
    }
}

/** Implementado por el Application. */
interface SessionComponentsOwner {
    val sessionComponents: SessionComponents
}

/** Acceso a la sesión desde cualquier Context (Activity, Service, Composable, Receiver). */
val Context.sessionComponents: SessionComponents
    get() = (applicationContext as SessionComponentsOwner).sessionComponents
