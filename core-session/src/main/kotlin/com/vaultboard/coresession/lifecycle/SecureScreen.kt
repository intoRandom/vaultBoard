// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureScreen.kt

package com.vaultboard.coresession.lifecycle

import android.graphics.RenderNode
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.components.restrictToAccessibilityTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Margin to return to the foreground after a [LockException] ends. */
private const val RETURN_MS = 1_000L

/** More than enough time for Compose to replace the locked screen. */
private const val REDRAW_MS = 500L

/** What to do when a protected screen is no longer visible. */
internal enum class LeaveAction {
    KEEP, WAIT_FOR_RETURN, LOCK;

    companion object {
        fun resolve(changingConfiguration: Boolean, lockException: Boolean): LeaveAction = when {
            changingConfiguration -> KEEP
            lockException -> WAIT_FOR_RETURN
            else -> LOCK
        }
    }
}

/** Prevents screenshots, recording and casting of this window while it is visible. */
fun Window.blockCaptures(block: Boolean) {
    setFlags(if (block) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
}

/**
 * Prevents other apps from drawing over this window while it is visible. The touch filter is a
 * fallback: on its own, a blue-light filter would leave the app unresponsive with no explanation.
 */
fun Window.blockOverlays() {
    setHideOverlayWindows(true)
    decorView.filterTouchesWhenObscured = true
}

/**
 * Single lifecycle rule, applied by [SecureActivity] (Main App and crypto panel,
 * definitions.md §5.8): runs [onLock] when going to the background, except with an active
 * [LockException], and blocks screenshots, overlay windows, autofill and reading through accessibility.
 *
 * Rotation and other configuration changes don't recreate the activity: each one declares them in
 * `android:configChanges` and Compose redraws itself, without losing forms or operations in progress.
 *
 * With [Window.blockCaptures], Android does not store the Recents thumbnail either: it draws it with the
 * theme's background color. That drawing belongs to the system and accepts no custom content (icon, blur).
 */
internal fun ComponentActivity.installSecureScreen(closePicker: () -> Unit, onLock: (LockReason) -> Unit) {
    /** Locking always includes closing the picker: otherwise it would stay on top of an already locked app. */
    fun lock(reason: LockReason) {
        closePicker()
        onLock(reason)
    }

    window.blockCaptures(true)
    window.blockOverlays()
    window.decorView.restrictToAccessibilityTools(true)
    // The autofill service (e.g. Google) does not see these fields or offer to save the passphrase.
    window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    enableEdgeToEdge()
    // Without recreation, the bar icons would not follow a light/dark theme change.
    addOnConfigurationChangedListener { enableEdgeToEdge() }

    lifecycle.addObserver(object : DefaultLifecycleObserver {
        private var waitingForReturn: Job? = null

        /** After [RETURN_MS], if the user is not here, it locks as on any exit. */
        private suspend fun lockUnlessReturned() {
            delay(RETURN_MS)
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) lock(LockReason.LEFT_APP)
        }

        init {
            lifecycleScope.launch {
                LockException.revocations.collect { reason ->
                    waitingForReturn?.cancel()
                    lock(reason)
                    // The panel asks for the unlock without closing: it must not stay open if the user does not return to it.
                    waitingForReturn = lifecycleScope.launch { lockUnlessReturned() }
                }
            }
            // Already locked (screen off, inactivity…): whatever the other app returns does not count.
            lifecycleScope.launch {
                sessionComponents.sessionVault.invalidations.collect {
                    LockException.end()
                    closePicker()
                    // Main, not immediate: after onStop has paused Compose.
                    launch(Dispatchers.Main) { redrawInBackground() }
                }
            }
        }

        override fun onStart(owner: LifecycleOwner) {
            waitingForReturn?.cancel()
            LockException.revokeIfExpired()
        }

        override fun onResume(owner: LifecycleOwner) {
            // The user returned without the picker answering. Biometrics ends on its own.
            if (LockException.current.value?.reason == LockException.Reason.PICKER) LockException.end()
        }

        override fun onStop(owner: LifecycleOwner) {
            when (LeaveAction.resolve(isChangingConfigurations, LockException.isActive)) {
                LeaveAction.KEEP -> Unit
                LeaveAction.LOCK -> lock(LockReason.LEFT_APP)
                // If the user is not here when the exception ends, it locks anyway.
                LeaveAction.WAIT_FOR_RETURN -> waitingForReturn = lifecycleScope.launch {
                    LockException.current.first { it == null }
                    lockUnlessReturned()
                }
            }
        }
    })
}

/**
 * In the background Compose does not redraw, and the previous screen would keep decrypted content in memory
 * until the user returned. After a lock it is allowed to redraw for a moment: it then discards that screen,
 * whichever it is.
 */
private suspend fun ComponentActivity.redrawInBackground() {
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return // already redrawing, or onStop will do it
    val content = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    val recomposer = content?.findViewTreeCompositionContext() as? Recomposer ?: return
    recomposer.resumeCompositionFrameClock()
    delay(REDRAW_MS)
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
    recomposer.pauseCompositionFrameClock()
    if (!content.isLaidOut) return // it was never drawn
    // Until it is drawn again, Compose keeps the last thing it drew. This is not shown anywhere.
    RenderNode("locked").run {
        content.draw(beginRecording(content.width, content.height))
        endRecording()
        discardDisplayList()
    }
}

/**
 * Reacts to any invalidation (background, screen off, timer, host change) at all three levels, also
 * with the app in the background, when Compose does not redraw.
 */
@Composable
fun OnSessionInvalidated(action: (LockReason) -> Unit) {
    val sessionVault = LocalContext.current.sessionComponents.sessionVault
    val currentAction by rememberUpdatedState(action)
    LaunchedEffect(sessionVault) { sessionVault.invalidations.collect { currentAction(it) } }
}
