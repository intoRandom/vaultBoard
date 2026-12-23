// app/src/main/kotlin/com/vaultboard/app/VaultBoardApplication.kt

package com.vaultboard.app

import android.app.Application
import android.os.StrictMode
import com.vaultboard.coreids.RiskMonitor
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.SessionComponentsOwner
import com.vaultboard.corestorage.RoomSecureStoreOpener

/**
 * Raíz de composición del proceso: crea las instancias compartidas y las expone a los módulos
 * por interfaces (SessionComponentsOwner), sin que ninguno dependa de esta clase.
 */
class VaultBoardApplication : Application(), SessionComponentsOwner {

    override val sessionComponents: SessionComponents by lazy {
        SessionComponents(
            this,
            RoomSecureStoreOpener(this),
            RiskMonitor(
                this,
                debugBuild = BuildConfig.DEBUG,
                officialSignature = null, // pendiente de la clave de release (definitions.md §18.7)
                simulatedRisks = ::simulatedRisks
            )
        )
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) enableStrictMode()
        sessionComponents.registerScreenOffInvalidation()
    }

    /** Solo debug: avisa en logcat (tag StrictMode) de E/S en el hilo principal y recursos sin cerrar. */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .penaltyLog()
                .build()
        )
    }
}
