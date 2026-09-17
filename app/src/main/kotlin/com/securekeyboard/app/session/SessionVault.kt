// app/src/main/kotlin/com/securekeyboard/app/session/SessionVault.kt

package com.securekeyboard.app.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class SecurityLevel {
    LOW,
    MEDIUM,
    HIGH
}

data class HostContext(val packageName: String, val timestamp: Long)

/**
 * Unified session vault, shared by Main App and IME via SecureKeyboardApplication. Pure state/
 * decision logic — no UI, no biometric prompting. Owns DB_KEY's lifetime, the identity private
 * key's lifetime, the single-focus host rule, and delegates inactivity timing to SessionGuard.
 *
 * level starts unresolved (null) — the vault is constructed once at process start, before entry
 * flow has read level_app. isSessionActive is exposed as StateFlow so Main/IME UI can react to
 * invalidation (timer, focus loss) by simply re-running the entry flow, no special-casing.
 */
class SessionVault(private val guard: SessionGuard) {

    private var level: SecurityLevel? = null
    private var dbKey: ByteArray? = null
    private var identityKey: ByteArray? = null
    private var activeHostContext: HostContext? = null

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive

    val currentLevel: SecurityLevel?
        get() = level

    fun registerHost(packageName: String, timestamp: Long = System.currentTimeMillis()): Boolean {
        val previous = activeHostContext
        val displaced = previous != null && previous.packageName != packageName
        if (displaced) invalidate()
        activeHostContext = HostContext(packageName, timestamp)
        return displaced
    }

    fun setLevel(newLevel: SecurityLevel) {
        level = newLevel
    }

    /** Called once right after a successful biometric+passphrase chain (setup or login). */
    fun adoptUnlockedDbKey(rawDbKey: ByteArray) {
        if (level == SecurityLevel.HIGH) {
            rawDbKey.fill(0)
            return
        }
        dbKey = rawDbKey
        _isSessionActive.value = true
		android.util.Log.d("SecureKeyboard", "adoptUnlockedDbKey: session set active, level=$level")
        guard.resetTimer()
    }

    /**
     * Identity private key follows its own rule (doc 4.1): passphrase-gated, never biometric-only.
     */
    fun adoptUnlockedIdentityKey(rawIdentityKey: ByteArray) {
        identityKey = rawIdentityKey
    }

    /**
     * For High, the caller owns the fresh key's lifecycle end-to-end (doc: derive once per flow,
     * reuse across every DB touch in that flow, zeroize once when the whole flow ends) — this no
     * longer zeroizes the passed-in array itself, since callers frequently reuse the same key across
     * several sequential withDbKey calls within one authenticated screen/flow.
     */
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T {
        if (level == SecurityLevel.HIGH) {
            val key = freshKeyForHighLevel
                ?: throw IllegalStateException("High level requires a freshly derived key per operation")
            val result = block(key)
            guard.resetTimer()
            return result
        }

        val key = dbKey ?: throw IllegalStateException("Session not unlocked")
        val result = block(key)
        guard.resetTimer()
        return result
    }

    fun <T> withIdentityKey(block: (ByteArray) -> T): T {
        val key = identityKey ?: throw IllegalStateException("Identity key not unlocked")
        val result = block(key)
        guard.resetTimer()
        return result
    }

    fun invalidate() {
		android.util.Log.d("SecureKeyboard", "invalidate() called", Exception("stacktrace"))
        dbKey?.fill(0)
        dbKey = null
        identityKey?.fill(0)
        identityKey = null
        activeHostContext = null
        guard.cancel()
        _isSessionActive.value = false
    }

    fun changeLevel(newLevel: SecurityLevel) {
        invalidate()
        level = newLevel
    }
}
