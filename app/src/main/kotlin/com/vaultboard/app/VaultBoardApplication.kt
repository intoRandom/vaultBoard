// app/src/main/kotlin/com/vaultboard/app/VaultBoardApplication.kt

package com.vaultboard.app

import android.app.Application
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.SessionComponentsOwner
import com.vaultboard.corestorage.RoomSecureStoreOpener

/**
 * Raíz de composición del proceso: crea las instancias compartidas y las expone a los módulos
 * por interfaces (SessionComponentsOwner), sin que ninguno dependa de esta clase.
 */
class VaultBoardApplication : Application(), SessionComponentsOwner {

    override val sessionComponents: SessionComponents by lazy {
        SessionComponents(this, RoomSecureStoreOpener(this))
    }

    override fun onCreate() {
        super.onCreate()
        sessionComponents.registerScreenOffInvalidation()
    }
}
