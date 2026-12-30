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
 * Una passphrase real se combina además con [deviceSecret], que no sale del teléfono: con una copia de los
 * datos no se puede probar ninguna en otro equipo.
 *
 * Argon2id tarda cientos de ms: wrap/unwrap son suspend y siempre corren en Dispatchers.Default, así
 * ningún caller puede bloquear el hilo principal.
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

    /** Completa un envelope de Low guardado antes de que existiera la key precalculada. */
    suspend fun precomputeEmptyPassphraseKey(envelope: PassphraseEnvelope): PassphraseEnvelope =
            withContext(Dispatchers.Default) {
        envelope.copy(emptyPassphraseKey = PassphraseKdf.deriveKey("", envelope.salt))
    }
}

data class PassphraseEnvelope(
        val ciphertext: ByteArray,
        val iv: ByteArray,
        val salt: ByteArray,
        /** Argon2id("", salt), solo en Low. Null si el envelope usa una passphrase real. */
        val emptyPassphraseKey: ByteArray? = null
)
