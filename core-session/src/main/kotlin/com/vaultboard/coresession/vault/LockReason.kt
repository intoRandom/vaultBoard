// core-session/src/main/kotlin/com/vaultboard/coresession/vault/LockReason.kt

package com.vaultboard.coresession.vault

import androidx.annotation.StringRes
import com.vaultboard.corei18n.R

/** Why it was locked. [message] is shown when asking for the unlock again ([SecurityAuthBlock][com.vaultboard.coresession.ui.SecurityAuthBlock]). */
enum class LockReason(@param:StringRes val message: Int) {
    /** Home, Recents, another app or screen off: Android does not guarantee which one reports first. */
    LEFT_APP(R.string.lock_reason_left_app),
    INACTIVITY(R.string.lock_reason_inactivity),
    PICKER_TIMEOUT(R.string.lock_reason_picker_timeout),
    BIOMETRICS_TIMEOUT(R.string.lock_reason_biometrics_timeout),
    SECURITY_CHANGED(R.string.lock_reason_security_changed),
    NEW_ALERT(R.string.lock_reason_new_alert)
}
