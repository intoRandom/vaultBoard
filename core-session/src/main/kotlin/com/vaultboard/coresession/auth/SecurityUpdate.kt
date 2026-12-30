// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityUpdate.kt

package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corestorage.PassphraseEnvelope

/**
 * Changes the passphrase in the two places where it is used: the DB_KEY envelope ([SecurityLevelStore]) and
 * the own key's envelope (DB). They cannot be written at once, and stopping halfway would leave the private
 * key inaccessible. That is why the former also stores a copy of the DB's new envelope: that write decides
 * the change. Before it, nothing has been done; after it, [finishPending] completes it when unlocking.
 */
internal class SecurityUpdate(private val levelStore: SecurityLevelStore, private val ownKeys: OwnKeyProtection) {

    /** Inside a transaction. Once it commits, the caller calls [SecurityLevelStore.clearPendingIdentity]. */
    suspend fun apply(
        transaction: SecureTransaction,
        newDbEnvelope: PassphraseEnvelope,
        newLevel: SecurityLevel,
        currentPassphrase: String,
        newPassphrase: String
    ) = with(transaction) {
        finishPending(this)
        val newIdentity = ownKeys.rewrap(identity.get() ?: error("No identity found"), currentPassphrase, newPassphrase)
        identity.save(newIdentity)
        settings.setSecurityLevel(newLevel)

        // Last: if anything before it fails, nothing changes.
        levelStore.writeSecurity(newLevel, newDbEnvelope, newIdentity.envelope())
    }

    /**
     * Completes an interrupted change in the DB; repeating it changes nothing. It goes before using the DB's key
     * or level. Returns whether something was pending: the caller clears it after the transaction commits.
     */
    suspend fun finishPending(transaction: SecureTransaction): Boolean = with(transaction) {
        val pending = levelStore.readPendingIdentity() ?: return false
        identity.get()?.let { identity.save(it.with(pending)) }
        levelStore.readAppLevel()?.let { settings.setSecurityLevel(it) }
        true
    }

    private fun StoredIdentity.envelope() = PassphraseEnvelope(envelopeCiphertext, envelopeIv, envelopeSalt)

    private fun StoredIdentity.with(envelope: PassphraseEnvelope) =
        withEnvelope(envelope.ciphertext, envelope.iv, envelope.salt)
}
