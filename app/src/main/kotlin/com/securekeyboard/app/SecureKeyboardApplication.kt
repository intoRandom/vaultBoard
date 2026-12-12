// app/src/main/kotlin/com/securekeyboard/app/SecureKeyboardApplication.kt

package com.securekeyboard.app

import android.app.Application
import com.securekeyboard.coresession.SessionComponents
import com.securekeyboard.coresession.SessionComponentsOwner
import com.securekeyboard.corestorage.RoomSecureStoreOpener

/**
 * Raíz de composición del proceso: crea las instancias compartidas y las expone a los módulos
 * por interfaces (SessionComponentsOwner), sin que ninguno dependa de esta clase.
 */
class SecureKeyboardApplication : Application(), SessionComponentsOwner {

    override val sessionComponents: SessionComponents by lazy {
        SessionComponents(this, RoomSecureStoreOpener(this))
    }

    override fun onCreate() {
        super.onCreate()
        sessionComponents.registerScreenOffInvalidation()
    }
}
