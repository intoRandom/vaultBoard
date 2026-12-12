// app/src/main/kotlin/com/securekeyboard/app/session/SecureKeyboardApplication.kt

package com.securekeyboard.app.session

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.securekeyboard.corestorage.RoomSecureStoreOpener
/**
 * Single process-scoped owner of SessionVault — the only shared instance Main App and IME use.
 */
class SecureKeyboardApplication : Application() {

    val sessionGuard: SessionGuard by lazy { SessionGuard(this) }
    val sessionVault: SessionVault by lazy { SessionVault(sessionGuard) }
    val secureDataAccess: SecureDataAccess by lazy {
        SecureDataAccess(sessionVault, RoomSecureStoreOpener(this))
    }
    val mainDataController: MainDataController by lazy { MainDataController(secureDataAccess) }

    /**
     * Screen-off is the one invalidation trigger that isn't already covered by SessionGuard's
     * timers (doc 4.7/4.8) or SessionVault's host-change rule — real device lock, independent of
     * which frontend (Main App Activity or IME Service) happens to be active. Registered here,
     * once, instead of relying on ProcessLifecycleOwner, which only reflects Activity visibility —
     * meaningless for the IME (a Service) and unreliable around BiometricGateActivity's own
     * transient show/finish cycle (false positives there caused session loss right after auth).
     */
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            sessionVault.invalidate()
        }
    }
    
    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
}