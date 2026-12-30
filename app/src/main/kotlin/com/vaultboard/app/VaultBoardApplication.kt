// app/src/main/kotlin/com/vaultboard/app/VaultBoardApplication.kt

package com.vaultboard.app

import android.app.Application
import android.os.StrictMode
import com.vaultboard.coreids.RiskMonitor
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.SessionComponentsOwner
import com.vaultboard.corestorage.RoomSecureStoreOpener

/**
 * Composition root of the process: creates the shared instances and exposes them to the modules
 * through interfaces (SessionComponentsOwner), so that none of them depends on this class.
 */
class VaultBoardApplication : Application(), SessionComponentsOwner {

    override val sessionComponents: SessionComponents by lazy {
        SessionComponents(
            this,
            RoomSecureStoreOpener(this),
            RiskMonitor(
                this,
                debugBuild = BuildConfig.DEBUG,
                officialSignature = null, // waiting for the release key (definitions.md §18.7)
                simulatedRisks = ::simulatedRisks
            )
        )
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) enableStrictMode()
        sessionComponents.registerScreenOffInvalidation()
    }

    /** Debug only: reports main-thread I/O and unclosed resources in logcat (tag StrictMode). */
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
