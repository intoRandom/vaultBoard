// core-session/src/main/kotlin/com/vaultboard/coresession/SessionComponents.kt

package com.vaultboard.coresession

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import com.vaultboard.coredomain.data.SecureStoreOpener
import com.vaultboard.coreids.RiskMonitor
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.auth.SecurityController
import com.vaultboard.coresession.auth.SecurityLevelStore
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.coresession.lifecycle.LockException
import com.vaultboard.coresession.privacy.PrivacySettings
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.LockTimes
import com.vaultboard.coresession.vault.SessionAlarm
import com.vaultboard.coresession.vault.SessionGuard
import com.vaultboard.coresession.vault.SessionVault

/**
 * Session instances shared by Main App and IME, one per process (definitions.md §4.4).
 * Created by the Application and exposed through [SessionComponentsOwner]; no module depends on the
 * concrete Application.
 */
class SessionComponents(context: Context, storeOpener: SecureStoreOpener, val riskMonitor: RiskMonitor) {

    private val appContext = context.applicationContext

    val lockTimes = LockTimes(appContext)
    val sessionGuard = SessionGuard(lockTimes::valueOf, SessionAlarm(appContext), SystemClock::elapsedRealtime)
    val sessionVault = SessionVault(sessionGuard)
    val secureDataAccess = SecureDataAccess(sessionVault, storeOpener)
    val mainDataController = MainDataController(secureDataAccess)
    val privacySettings = PrivacySettings(appContext)

    init {
        sessionVault.onLocked = mainDataController::clear
    }

    fun newEntryController() = EntryController(appContext, sessionVault, secureDataAccess)

    fun newSecurityController() =
        SecurityController(sessionVault, secureDataAccess, SecurityLevelStore(appContext))

    /** Another app is being used for a vaultBoard step (picking a file): it is not a host. */
    fun isOwnStep(packageName: String?): Boolean =
        LockException.isActive && packageName == LockException.current.value?.allowedPackage

    /** The keyboard is shown in [packageName], another app: it becomes the host and everyone else's session is locked. */
    fun onKeyboardShownIn(packageName: String) {
        if (isOwnStep(packageName)) return
        LockException.revoke()
        sessionVault.registerHost(packageName)
    }

    /**
     * The keyboard was hidden in [packageName]. The deadline only changes if the session belongs to that app:
     * after picking a file it hides in the picker, and the Main App keeps its own.
     */
    fun onKeyboardHiddenIn(packageName: String?) {
        if (sessionVault.isSessionActive.value && sessionVault.isHost(packageName)) {
            sessionGuard.enterImeBackgroundContext()
        }
    }

    /**
     * A real screen lock invalidates the session no matter which frontend is active
     * (definitions.md §4.7). Registered once, from Application.onCreate. ProcessLifecycleOwner is not
     * used: it only reflects Activities (useless for the IME, which is a Service) and gives false
     * positives with the show/finish of BiometricGateActivity.
     */
    fun registerScreenOffInvalidation() {
        appContext.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = sessionVault.invalidate(LockReason.LEFT_APP)
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF)
        )
    }
}

/** Implemented by the Application. */
interface SessionComponentsOwner {
    val sessionComponents: SessionComponents
}

/** Access to the session from any Context (Activity, Service, Composable, Receiver). */
val Context.sessionComponents: SessionComponents
    get() = (applicationContext as SessionComponentsOwner).sessionComponents
