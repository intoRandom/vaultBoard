// core-storage/src/main/kotlin/com/vaultboard/corestorage/PassphraseEnvelopeCipher.kt

package com.vaultboard.corestorage

import com.vaultboard.corecrypto.AeadCipher
import com.vaultboard.corekeystore.DeviceSecret
import com.vaultboard.corekeystore.KeystoreDeviceSecret
import com.vaultboard.corekeystore.WrappedKeyMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single passphrase-layer envelope, used for both DB_KEY's WrappedKeyMaterial and identity private
 * key's WrappedKeyMaterial (doc: both require the same second factor). No behavioral difference
 * between the two use cases, so one type instead of two near-identical classes.
 *
 * Low level: passphrase = "". Its derived key is no secret (anyone can compute it from the salt), so
 * it is computed once in wrap and kept in [PassphraseEnvelope.emptyPassphraseKey]: unlocking skips
 * Argon2id. With a real passphrase nothing derived from it is ever kept.
 *
 * A real passphrase is also combined with [deviceSecret], which never leaves the phone: with a copy of the
 * data, no passphrase can be tried on another machine.
 *
 * Argon2id takes hundreds of ms: wrap/unwrap are suspend and always run on Dispatchers.Default, so no
 * caller can block the main thread.
 */
class PassphraseEnvelopeCipher(private val deviceSecret: DeviceSecret = KeystoreDeviceSecret()) {

    suspend fun wrap(inner: WrappedKeyMaterial, passphrase: String): PassphraseEnvelope =
            withContext(Dispatchers.Default) {
        val salt = PassphraseKdf.newSalt()
        val derivedKey = deriveKey(passphrase, salt, creating = true)

        val encrypted = AeadCipher.encrypt(derivedKey, WrappedKeyMaterialCodec.encode(inner))
        PassphraseEnvelope(
                ciphertext = encrypted.ciphertext,
                iv = encrypted.nonce,
                salt = salt,
                emptyPassphraseKey = if (passphrase.isEmpty()) derivedKey else null
        )
    }

    suspend fun unwrap(envelope: PassphraseEnvelope, passphrase: String): WrappedKeyMaterial =
            withContext(Dispatchers.Default) {
        val precomputed = envelope.emptyPassphraseKey.takeIf { passphrase.isEmpty() }
        val derivedKey = precomputed ?: deriveKey(passphrase, envelope.salt, creating = false)
        WrappedKeyMaterialCodec.decode(AeadCipher.decrypt(derivedKey, envelope.iv, envelope.ciphertext))
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, creating: Boolean): ByteArray {
        val derived = PassphraseKdf.deriveKey(passphrase, salt)
        if (passphrase.isEmpty()) return derived
        return try {
            deviceSecret.bind(derived, createIfMissing = creating)
        } finally {
            derived.fill(0)
        }
    }

    /** Completes a Low envelope saved before the precomputed key existed. */
    suspend fun precomputeEmptyPassphraseKey(envelope: PassphraseEnvelope): PassphraseEnvelope =
            withContext(Dispatchers.Default) {
        envelope.copy(emptyPassphraseKey = PassphraseKdf.deriveKey("", envelope.salt))
    }
}

data class PassphraseEnvelope(
        val ciphertext: ByteArray,
        val iv: ByteArray,
        val salt: ByteArray,
        /** Argon2id("", salt), Low only. Null if the envelope uses a real passphrase. */
        val emptyPassphraseKey: ByteArray? = null
)
