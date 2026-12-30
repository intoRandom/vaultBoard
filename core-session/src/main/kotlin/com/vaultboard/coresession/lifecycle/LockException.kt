// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/LockException.kt

package com.vaultboard.coresession.lifecycle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.LockTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Biometrics limit: not configurable. */
private const val BIOMETRICS_MS = 60_000L

/** Draws the biometric prompt and, if the phone's password is used, its text field. */
private const val SYSTEM_UI = "com.android.systemui"

/** Reasons with which Android reports that the user left through Home or Recents (buttons or gestures). */
private val LEAVE_REASONS = setOf("homekey", "recentapps", "fs_gesture")

/** Current exception and its limit. Pure logic, separated from Android so it can be tested. */
internal class LockExceptionState(private val now: () -> Long) {

    /** Identifies a single exit: a result is only valid with its own ticket and in time. */
    class Ticket(val reason: LockException.Reason, val endsAt: Long, val allowedPackage: String?)

    private val _current = MutableStateFlow<Ticket?>(null)
    val current: StateFlow<Ticket?> = _current

    val isActive: Boolean
        get() = current.value.let { it != null && now() < it.endsAt }
    val isExpired: Boolean
        get() = current.value != null && !isActive

    fun begin(reason: LockException.Reason, durationMs: Long, allowedPackage: String?): Ticket =
        Ticket(reason, now() + durationMs, allowedPackage).also { _current.value = it }

    fun accepts(ticket: Ticket): Boolean = isActive && current.value === ticket

    fun end() {
        _current.value = null
    }
}

/**
 * The ONLY way for a protected screen not to lock when leaving it (docs/design.md §5.8). Do not add another:
 * `internal` prevents its use outside this module and ArchitectureTest checks who uses it inside.
 *
 * It ends with the result ([finish]) or is revoked ([revoke]) and locks: when its time runs out, on Home or
 * Recents, and when typing in another app. Any session invalidation, such as turning the screen off, also
 * ends it. While it lasts, its limit replaces the inactivity one. Use on the main thread only.
 */
internal object LockException {

    enum class Reason {
        /** Picking a file or an image ([com.vaultboard.coresession.files.PickFileButton]). */
        PICKER,
        /** Fingerprint or phone PIN prompt. */
        BIOMETRICS
    }

    private val state = LockExceptionState { SystemClock.elapsedRealtime() }
    private val scope = MainScope()
    private var limit: Job? = null
    /** Undoes what [begin] changed outside of here. */
    private var release: () -> Unit = {}

    private val _revocations = MutableSharedFlow<LockReason>(extraBufferCapacity = 1)
    /** Revoked without a result: screens close the picker and lock. */
    val revocations: SharedFlow<LockReason> = _revocations

    val current: StateFlow<LockExceptionState.Ticket?> = state.current
    val isActive: Boolean
        get() = state.isActive

    /** [allowedPackage]: app in which typing is allowed meanwhile. */
    fun begin(context: Context, reason: Reason, allowedPackage: String = SYSTEM_UI): LockExceptionState.Ticket {
        end()
        val appContext = context.applicationContext
        val session = appContext.sessionComponents
        val durationMs = when (reason) {
            Reason.PICKER -> session.lockTimes.valueOf(LockTime.PICKER)
            Reason.BIOMETRICS -> BIOMETRICS_MS
        }
        val leaveReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getStringExtra("reason") in LEAVE_REASONS) revoke()
            }
        }
        // Exported: on some phones the launcher sends it. Forging it only achieves a lock.
        @Suppress("DEPRECATION")
        ContextCompat.registerReceiver(
            appContext, leaveReceiver, IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), ContextCompat.RECEIVER_EXPORTED
        )
        session.sessionGuard.pause()
        release = {
            appContext.unregisterReceiver(leaveReceiver)
            session.sessionGuard.resume()
        }
        val ticket = state.begin(reason, durationMs, allowedPackage)
        limit = scope.launch {
            delay(durationMs)
            expire()
        }
        return ticket
    }

    /** The result of [ticket] arrived. false: it was locked before, and the result is discarded. */
    fun finish(ticket: LockExceptionState.Ticket): Boolean {
        val accepted = state.accepts(ticket)
        if (state.current.value === ticket) end()
        return accepted
    }

    /** Revokes the exception and locks. */
    fun revoke(reason: LockReason = LockReason.LEFT_APP) {
        if (state.current.value == null) return
        end()
        _revocations.tryEmit(reason)
    }

    /** With the process suspended, the limit may have expired without running. */
    fun revokeIfExpired() {
        if (state.isExpired) expire()
    }

    private fun expire() = revoke(
        if (state.current.value?.reason == Reason.PICKER) LockReason.PICKER_TIMEOUT else LockReason.BIOMETRICS_TIMEOUT
    )

    /** Ends without locking: the user already returned, or it is already locked. */
    fun end() {
        limit?.cancel()
        limit = null
        state.end()
        release()
        release = {}
    }
}
