// core-session/src/main/kotlin/com/vaultboard/coresession/auth/OwnKeyProtection.kt

package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.corestorage.IdentityKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher

/**
 * The only place that protects and opens the user's own private key (X25519): one Keystore layer and
 * another with the passphrase. A wrong passphrase throws AEADBadTagException.
 */
class OwnKeyProtection(private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()) {

    private val keyProvider by lazy { IdentityKeyProvider() }

    /** Wizard only: discards the Keystore key that a previous installation may have left. */
    internal fun reset() = keyProvider.ensureFreshWrappingKey()

    /** The caller still owns [privateKey] and zeroizes it. */
    suspend fun protect(publicKey: ByteArray, privateKey: ByteArray, passphrase: String): StoredIdentity {
        val envelope = envelopeCipher.wrap(keyProvider.wrap(privateKey), passphrase)
        return StoredIdentity(
            publicKey = publicKey,
            envelopeCiphertext = envelope.ciphertext,
            envelopeIv = envelope.iv,
            envelopeSalt = envelope.salt
        )
    }

    /** Private key in the clear only during [block]. */
    suspend fun <T> withPrivateKey(stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T): T {
        val privateKey = keyProvider.unwrap(openEnvelope(stored, passphrase))
        try {
            return block(privateKey)
        } finally {
            privateKey.fill(0)
        }
    }

    /** Changes only the passphrase layer: the key stays encrypted by Keystore at all times. */
    internal suspend fun rewrap(
        stored: StoredIdentity, currentPassphrase: String, newPassphrase: String
    ): StoredIdentity {
        val envelope = envelopeCipher.wrap(openEnvelope(stored, currentPassphrase), newPassphrase)
        return stored.withEnvelope(envelope.ciphertext, envelope.iv, envelope.salt)
    }

    private suspend fun openEnvelope(stored: StoredIdentity, passphrase: String): WrappedKeyMaterial =
        envelopeCipher.unwrap(
            PassphraseEnvelope(stored.envelopeCiphertext, stored.envelopeIv, stored.envelopeSalt), passphrase
        )
}
