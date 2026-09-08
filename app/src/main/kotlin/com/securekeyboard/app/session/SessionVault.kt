// app/src/main/kotlin/com/securekeyboard/app/session/SessionVault.kt

package com.securekeyboard.app.session

import com.securekeyboard.corestorage.AuthenticatedStorageAccess

enum class SecurityLevel {
    LOW,
    MEDIUM,
    HIGH
}

data class HostContext(val packageName: String, val timestamp: Long)

/**
 * Unified session vault. Pure state/decision logic — no UI, no biometric prompting, no
 * orchestration of multi-step flows (that's AppUnlockController). This class only owns DB_KEY's
 * lifetime and the single-focus host rule.
 *
 * Callers never receive the raw DB_KEY directly — withDbKey() runs the caller's block with it and
 * enforces retention policy (Low/Medium: cache after first use; High: zeroize immediately after the
 * block returns) in exactly one place, regardless of how many call sites use it.
 */
class SessionVault(
        private var level: SecurityLevel,
        private val storageAccess: AuthenticatedStorageAccess = AuthenticatedStorageAccess()
) {

    private var dbKey: ByteArray? = null
    private var activeHostContext: HostContext? = null
    private var lastAuthTimestamp: Long? = null

    val isSessionActive: Boolean
        get() = dbKey != null

    fun registerHost(packageName: String, timestamp: Long = System.currentTimeMillis()): Boolean {
        val previous = activeHostContext
        val displaced = previous != null && previous.packageName != packageName
        if (displaced) invalidate()
        activeHostContext = HostContext(packageName, timestamp)
        return displaced
    }

    /**
     * Called once by AppUnlockController right after a successful biometric+passphrase chain (setup
     * or login). Applies retention policy immediately: Low/Medium cache, High discards.
     */
    fun adoptUnlockedDbKey(rawDbKey: ByteArray) {
        if (level == SecurityLevel.HIGH) {
            rawDbKey.fill(0)
            return
        }
        dbKey = rawDbKey
        lastAuthTimestamp = System.currentTimeMillis()
    }

    /**
     * Every DB/Keystore-consuming operation goes through here instead of touching dbKey directly.
     * Low/Medium: reuses the cached key if present. High: caller must have already re-derived a
     * fresh key for this single operation (via AuthenticatedStorageAccess) and passes it in;
     * zeroized right after the block, regardless of the block's outcome.
     */
    suspend fun <T> withDbKey(freshKeyForHighLevel: ByteArray? = null, block: suspend (ByteArray) -> T): T {
        if (level == SecurityLevel.HIGH) {
            val key = freshKeyForHighLevel
                ?: throw IllegalStateException("High level requires a freshly derived key per operation")
            try {
                return block(key)
            } finally {
                key.fill(0)
            }
        }

        val key = dbKey ?: throw IllegalStateException("Session not unlocked")
        return block(key)
    }

    fun releaseAfterAction() {
        // No-op for Low/Medium (key persists until invalidate()); High already zeroizes inside
        // withDbKey(). Kept for callers that still expect an explicit end-of-action hook.
    }

    fun invalidate() {
        dbKey?.fill(0)
        dbKey = null
        activeHostContext = null
        lastAuthTimestamp = null
    }

    fun changeLevel(newLevel: SecurityLevel) {
        invalidate()
        level = newLevel
    }
}
