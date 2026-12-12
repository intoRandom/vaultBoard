// core-session/src/main/kotlin/com/vaultboard/coresession/auth/BiometricAvailability.kt

package com.vaultboard.coresession.auth

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators

object BiometricAvailability {

    fun isAvailable(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        val result =
                manager.canAuthenticate(
                        Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
                )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }
}
