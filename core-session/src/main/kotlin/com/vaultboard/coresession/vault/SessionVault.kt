// core-session/src/main/kotlin/com/vaultboard/coresession/vault/SessionVault.kt

package com.vaultboard.coresession.vault

import com.vaultboard.coredomain.model.SecurityLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class HostContext(val packageName: String, val timestamp: Long)

/**
 * The session was locked while in use or being opened. It is a cancellation, not a failure to show: whoever
 * locked it already decides what is displayed.
 */
class LockedException : CancellationException("Session locked")

/**
 * Unified session vault, shared by Main App and IME via SessionComponents. Pure state/
 * decision logic — no UI, no biometric prompting. Owns DB_KEY's lifetime, the single-focus host rule, and delegates inactivity timing to SessionGuard.
 *
 * level starts unresolved (null) — the vault is constructed once at process start, before entry
 * flow has read level_app. UI reacts to [invalidations] by simply
 * re-running the entry flow, no special-casing. Use on the main thread only.
 */
class SessionVault(private val guard: SessionGuard) {

    private var level: SecurityLevel? = null
    private var dbKey: ByteArray? = null
    private var activeHostContext: HostContext? = null

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive

    private val _invalidations = MutableSharedFlow<LockReason>(extraBufferCapacity = 1)

    /**
     * One notice per [invalidate]. For whoever keeps their own key in High (crypto panel):
     * there [isSessionActive] never becomes true, so it is no use as a signal.
     */
    val invalidations: SharedFlow<LockReason> = _invalidations

    /**
     * How many times it has been locked. Whoever asks for the fingerprint notes it beforehand: if it differs at
     * the end, there was a lock in between and what was obtained is not valid.
     */
    @Volatile
    var lockCount = 0
        private set

    /** Erases the data shared by the whole process. It goes inside [invalidate]: it does not wait for any screen. */
    var onLocked: () -> Unit = {}

    init {
        guard.onExpired = { invalidate(LockReason.INACTIVITY) }
    }

    val currentLevel: SecurityLevel?
        get() = level

    fun registerHost(packageName: String, timestamp: Long = System.currentTimeMillis()): Boolean {
        val previous = activeHostContext
        val displaced = previous != null && previous.packageName != packageName
        if (displaced) invalidate(LockReason.LEFT_APP)
        activeHostContext = HostContext(packageName, timestamp)
        return displaced
    }

    /** [packageName] is the app the current session belongs to. */
    fun isHost(packageName: String?): Boolean = packageName != null && activeHostContext?.packageName == packageName

    fun setLevel(newLevel: SecurityLevel) {
        level = newLevel
    }

    /**
     * Opens the session after authenticating (initial setup or login). [startedAt]: [lockCount] at the start.
     * False, with the key erased, if it was locked since then or if the level is High, which never keeps it.
     */
    fun adoptUnlockedDbKey(rawDbKey: ByteArray, startedAt: Int): Boolean {
        if (level == SecurityLevel.HIGH || startedAt != lockCount) {
            rawDbKey.fill(0)
            return false
        }
        dbKey?.fill(0)
        dbKey = rawDbKey
        _isSessionActive.value = true
        guard.enterForegroundContext() // there is never a stored key without a time limit
        return true
    }

    /**
     * For High, the caller owns the fresh key's lifecycle end-to-end (doc: derive once per flow,
     * reuse across every DB touch in that flow, zeroize once when the whole flow ends) — this no
     * longer zeroizes the passed-in array itself, since callers frequently reuse the same key across
     * several sequential withDbKey calls within one authenticated screen/flow.
     */
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T {
        if (guard.expireIfDue()) throw LockedException()
        if (level == SecurityLevel.HIGH) {
            val key = freshKeyForHighLevel
                ?: throw IllegalStateException("High level requires a freshly derived key per operation")
            return withKeyCopy(key, block)
        }

        val key = dbKey ?: throw IllegalStateException("Session not unlocked")
        return withKeyCopy(key, block)
    }

    /**
     * The block runs on another thread: it receives its own copy so that invalidate() (or the caller in
     * High) can zeroize the original without corrupting an operation already in progress.
     */
    private suspend fun <T> withKeyCopy(key: ByteArray, block: suspend (ByteArray) -> T): T {
        val copy = key.copyOf()
        try {
            val result = block(copy)
            guard.resetTimer()
            return result
        } finally {
            copy.fill(0)
        }
    }

    fun invalidate(reason: LockReason) {
        lockCount++
        dbKey?.fill(0)
        dbKey = null
        // activeHostContext is kept: if it were cleared, a new session opened after the timeout
        // would survive the next app change.
        guard.cancel()
        _isSessionActive.value = false
        onLocked()
        _invalidations.tryEmit(reason)
    }

    /**
     * [packageName] went to the background. Android may report it late: if another app is already the host,
     * the current session is theirs and is not touched (the previous one was invalidated in [registerHost]).
     */
    fun releaseHost(packageName: String, reason: LockReason) {
        if (activeHostContext?.packageName == packageName) invalidate(reason)
    }
}
