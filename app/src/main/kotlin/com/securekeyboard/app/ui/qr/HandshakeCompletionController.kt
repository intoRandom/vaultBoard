// app/src/main/kotlin/com/securekeyboard/app/ui/qr/HandshakeCompletionController.kt

package com.securekeyboard.app.ui.qr

import android.content.Context
import com.securekeyboard.app.session.SessionVault
import com.securekeyboard.corecrypto.Fingerprint
import com.securekeyboard.corecrypto.KeyAgreement
import com.securekeyboard.corecrypto.RatchetInit
import com.securekeyboard.corestorage.IdentityKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelope
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.corestorage.SecureDatabase
import com.securekeyboard.corestorage.entities.ContactEntity
import com.securekeyboard.corestorage.entities.PendingHandshakeEntity
import com.securekeyboard.corestorage.entities.RatchetStateEntity

/**
 * Orchestrates the handshake's DB-touching half: resolving the identity private key (transiently —
 * doc: never cached, unlike DB_KEY), deriving the shared secret + initial ratchet chains, and
 * persisting the new contact. Never touches biometrics/BiometricGateActivity directly — the caller
 * (QrHandshakeScreen) already ran the critical-action gate and hands over a resolved DB_KEY access
 * path (via SessionVault.withDbKey) plus the passphrase needed for the identity envelope layer.
 */
class HandshakeCompletionController(
        private val context: Context,
        private val sessionVault: SessionVault,
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    /** Step 1 of the initiator flow: persist the pending INIT so it survives app restarts. */
    /**
     * Step 1 of the initiator flow: persist the pending INIT so it survives app restarts. Returns
     * the refreshed MainAppData from the same DB session (doc: reuse the auth already spent here,
     * never trigger a second one just to reload).
     */
    suspend fun recordPendingInit(
            version: Int,
            ratchetMode: Int,
            freshDbKeyForHigh: ByteArray? = null
    ): com.securekeyboard.app.session.MainAppData {
        return sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                database.pendingHandshakeDao()
                        .insert(
                                PendingHandshakeEntity(
                                        version = version,
                                        ratchetMode = ratchetMode,
                                        createdAt = System.currentTimeMillis()
                                )
                        )
                com.securekeyboard.app.session.MainAppData(
                        contacts = database.contactDao().getAllSummaries(),
                        pendingHandshake = database.pendingHandshakeDao().get()
                )
            } finally {
                database.close()
            }
        }
    }

    suspend fun readPendingInit(freshDbKeyForHigh: ByteArray? = null): PendingHandshakeEntity? {
        return sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                database.pendingHandshakeDao().get()
            } finally {
                database.close()
            }
        }
    }

    suspend fun completeHandshake(
            contactName: String,
            localPublicKey: ByteArray,
            remotePublicKey: ByteArray,
            passphrase: String,
            freshDbKeyForHigh: ByteArray? = null
    ): com.securekeyboard.app.session.MainAppData {
        return sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                val identity =
                        database.identityDao().get() ?: error("No identity found")

                val envelope =
                        PassphraseEnvelope(
                                ciphertext = identity.envelopeCiphertext,
                                iv = identity.envelopeIv,
                                salt = identity.envelopeSalt
                        )
                val innerWrapped = envelopeCipher.unwrap(envelope, passphrase)
                val rawPrivateKey = identityKeyProvider.unwrap(innerWrapped)

                try {
                    val sharedSecret = KeyAgreement.deriveSharedSecret(rawPrivateKey, remotePublicKey)
                    try {
                        val chains =
                                RatchetInit.deriveInitialChains(
                                        sharedSecret,
                                        localPublicKey,
                                        remotePublicKey
                                )

                        val contact =
                                ContactEntity(
                                        name = contactName,
                                        publicKey = remotePublicKey,
                                        fingerprint = Fingerprint.of(remotePublicKey)
                                )
                        val contactId = database.contactDao().insert(contact)

                        database.ratchetStateDao()
                                .insert(
                                        RatchetStateEntity(
                                                contactId = contactId,
                                                chainKeySend = chains.sendChainKey,
                                                chainKeyReceive = chains.receiveChainKey
                                        )
                                )
                    } finally {
                        sharedSecret.fill(0)
                    }
                } finally {
                    rawPrivateKey.fill(0)
                }

                database.pendingHandshakeDao().clear()

                com.securekeyboard.app.session.MainAppData(
                        contacts = database.contactDao().getAllSummaries(),
                        pendingHandshake = database.pendingHandshakeDao().get()
                )
            } finally {
                database.close()
            }
        }
    }

    suspend fun clearPending(freshDbKeyForHigh: ByteArray? = null) {
        sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                database.pendingHandshakeDao().clear()
            } finally {
                database.close()
            }
        }
    }

    suspend fun readLocalPublicKey(freshDbKeyForHigh: ByteArray? = null): ByteArray {
        return sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                database.identityDao().get()?.publicKey ?: error("No identity found")
            } finally {
                database.close()
            }
        }
    }
}
