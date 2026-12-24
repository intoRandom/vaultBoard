// core-session/src/main/kotlin/com/vaultboard/coresession/auth/OwnKeyProtection.kt

package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.corestorage.IdentityKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher

/**
 * Único sitio que protege y abre las claves privadas propias (X25519 y ML-KEM): una capa de Keystore y
 * otra con la passphrase. Una passphrase equivocada lanza AEADBadTagException.
 */
class OwnKeyProtection {

    private val keyProvider = IdentityKeyProvider()
    private val envelopeCipher = PassphraseEnvelopeCipher()

    /** Solo el wizard: descarta la clave de Keystore que pudo dejar una instalación anterior. */
    internal fun reset() = keyProvider.ensureFreshWrappingKey()

    /** El caller sigue siendo dueño de [privateKey] y la zeroiza. */
    suspend fun protect(publicKey: ByteArray, privateKey: ByteArray, passphrase: String): StoredIdentity {
        val inner = keyProvider.wrap(privateKey)
        val envelope = envelopeCipher.wrap(inner, passphrase)
        return StoredIdentity(
            publicKey = publicKey,
            innerCiphertext = inner.ciphertext,
            innerIv = inner.iv,
            envelopeCiphertext = envelope.ciphertext,
            envelopeIv = envelope.iv,
            envelopeSalt = envelope.salt
        )
    }

    /** Clave privada en claro solo durante [block]. */
    suspend fun <T> withPrivateKey(stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T): T {
        val privateKey = keyProvider.unwrap(openEnvelope(stored, passphrase))
        try {
            return block(privateKey)
        } finally {
            privateKey.fill(0)
        }
    }

    suspend fun checkPassphrase(stored: StoredIdentity, passphrase: String) {
        openEnvelope(stored, passphrase)
    }

    /** Cambia solo la capa de passphrase, sin abrir la clave. */
    internal suspend fun rewrap(stored: StoredIdentity, newPassphrase: String): StoredIdentity {
        val envelope = envelopeCipher.wrap(WrappedKeyMaterial(stored.innerCiphertext, stored.innerIv), newPassphrase)
        return stored.withEnvelope(envelope.ciphertext, envelope.iv, envelope.salt)
    }

    private suspend fun openEnvelope(stored: StoredIdentity, passphrase: String): WrappedKeyMaterial =
        envelopeCipher.unwrap(
            PassphraseEnvelope(stored.envelopeCiphertext, stored.envelopeIv, stored.envelopeSalt), passphrase
        )
}
