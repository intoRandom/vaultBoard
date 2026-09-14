// app/src/main/kotlin/com/securekeyboard/app/session/SecureKeyboardApplication.kt

package com.securekeyboard.app.session

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Single process-scoped owner of SessionVault — the only shared instance Main App and IME use.
 *
 * ProcessLifecycleOwner observes the whole process going background/foreground, not individual
 * Activity transitions — this is what lets BiometricGateActivity launch on top of MainActivity
 * without falsely triggering invalidation (doc: minimizing the app, i.e. the whole process leaving
 * foreground, is what should end the session — not internal navigation).
 */
class SecureKeyboardApplication : Application() {

    val sessionGuard: SessionGuard by lazy { SessionGuard(this) }
    val sessionVault: SessionVault by lazy { SessionVault(sessionGuard) }
    val mainDataController: MainDataController by lazy { MainDataController(this, sessionVault) }
    
    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    sessionVault.invalidate()
                }
            }
        )
    }
}