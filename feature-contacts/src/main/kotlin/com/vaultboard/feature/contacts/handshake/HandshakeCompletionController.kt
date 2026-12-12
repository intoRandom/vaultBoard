// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/HandshakeCompletionController.kt

package com.vaultboard.feature.contacts.handshake

import com.vaultboard.corecrypto.Fingerprint
import com.vaultboard.corecrypto.KeyAgreement
import com.vaultboard.corecrypto.RatchetInit
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coresession.data.MainAppData
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.corestorage.IdentityKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher

/**
 * Orchestrates the handshake's DB-touching half: resolving the identity private key (transiently —
 * doc: never cached, unlike DB_KEY), deriving the shared secret + initial ratchet chains, and
 * persisting the new contact. Never touches biometrics/BiometricGateActivity directly — the caller
 * (CreateQrScreen / ScanQrScreen) already ran the critical-action gate and hands over a resolved DB_KEY access
 * path (via SecureDataAccess.transaction) plus the passphrase needed for the identity envelope layer.
 */
class HandshakeCompletionController(
        private val dataAccess: SecureDataAccess,
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {
    suspend fun completeHandshake(
            contactName: String,
            localPublicKey: ByteArray,
            remotePublicKey: ByteArray,
            passphrase: String,
            freshDbKeyForHigh: ByteArray? = null
    ): MainAppData {
        return dataAccess.transaction(freshDbKeyForHigh) {
            val storedIdentity = identity.get() ?: error("No identity found")

            val envelope =
                    PassphraseEnvelope(
                            ciphertext = storedIdentity.envelopeCiphertext,
                            iv = storedIdentity.envelopeIv,
                            salt = storedIdentity.envelopeSalt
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

                    val contactId = contacts.insert(
                            Contact(
                                    name = contactName,
                                    publicKey = remotePublicKey,
                                    fingerprint = Fingerprint.of(remotePublicKey)
                            )
                    )

                    ratchetStates.save(
                            RatchetState(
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

            MainAppData(contacts = contacts.getAllSummaries())
        }
    }

    suspend fun readLocalPublicKey(freshDbKeyForHigh: ByteArray? = null): ByteArray {
        return dataAccess.transaction(freshDbKeyForHigh) {
            identity.get()?.publicKey ?: error("No identity found")
        }
    }
}
