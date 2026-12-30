// core-session/src/main/kotlin/com/vaultboard/coresession/data/SecureDataAccess.kt

package com.vaultboard.coresession.data

import com.vaultboard.coredomain.data.SecureStoreOpener
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coresession.vault.SessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single access point to the encrypted data. Opens the DB within an authenticated operation and
 * closes it when the block ends; no component keeps repositories or a connection outside of it
 * (docs/design.md §5.4 — a High level requirement).
 *
 * The block runs on Dispatchers.IO: it must not touch the UI or InputConnection. Operations are
 * serialized (two simultaneous sends cannot use the same ratchet step), so a block cannot open
 * another transaction. Once started, the operation finishes even if the caller is cancelled
 * (screen closed), and it is saved completely or not at all.
 */
class SecureDataAccess(
    private val vault: SessionVault,
    private val opener: SecureStoreOpener
) {
    private val mutex = Mutex()

    @Volatile
    private var startedAt = 0

    /** Inside an operation: the session was locked since it was requested, and what was read must no longer be kept. */
    internal val lockedMeanwhile: Boolean get() = vault.lockCount != startedAt

    /**
     * Operation with the session's DB_KEY. Low/Medium: [freshKeyForHigh] = null, uses the cached
     * key. High: the caller passes the key derived for this flow and zeroizes it at the end.
     */
    suspend fun <T> transaction(
        freshKeyForHigh: ByteArray? = null,
        block: suspend SecureTransaction.() -> T
    ): T = vault.withDbKey(freshKeyForHigh) { dbKey -> withRawKey(dbKey, block) }

    /**
     * For flows that handle their own DB_KEY outside the session (wizard, security change).
     * The caller owns the key and zeroizes it.
     */
    suspend fun <T> withRawKey(dbKey: ByteArray, block: suspend SecureTransaction.() -> T): T {
        val requestedAt = vault.lockCount // before waiting for its turn
        return mutex.withLock {
            startedAt = requestedAt
            withContext(NonCancellable + Dispatchers.IO) {
                opener.open(dbKey).use { session -> session.atomically(block) }
            }
        }
    }
}
