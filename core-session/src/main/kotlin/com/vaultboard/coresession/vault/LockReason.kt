// core-session/src/main/kotlin/com/vaultboard/coresession/vault/LockReason.kt

package com.vaultboard.coresession.vault

import androidx.annotation.StringRes
import com.vaultboard.corei18n.R

/** Por qué se bloqueó. [message] se muestra al volver a pedir el desbloqueo ([SecurityAuthBlock][com.vaultboard.coresession.ui.SecurityAuthBlock]). */
enum class LockReason(@param:StringRes val message: Int) {
    /** Inicio, Recientes, otra app o pantalla apagada: Android no asegura cuál avisa primero. */
    LEFT_APP(R.string.lock_reason_left_app),
    INACTIVITY(R.string.lock_reason_inactivity),
    PICKER_TIMEOUT(R.string.lock_reason_picker_timeout),
    BIOMETRICS_TIMEOUT(R.string.lock_reason_biometrics_timeout),
    SECURITY_CHANGED(R.string.lock_reason_security_changed),
    NEW_ALERT(R.string.lock_reason_new_alert)
}
