// core-storage/src/main/kotlin/com/securekeyboard/corestorage/PassphraseEnvelopeCipher.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.WrappedKeyMaterial
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Single passphrase-layer envelope, used for both DB_KEY's WrappedKeyMaterial and identity private
 * key's WrappedKeyMaterial (doc: both require the same second factor). No behavioral difference
 * between the two use cases, so one type instead of two near-identical classes.
 *
 * Low level: passphrase = "" — KDF still runs (deterministic, no real secret), same code path
 * regardless of level.
 */
class PassphraseEnvelopeCipher {

    fun wrap(inner: WrappedKeyMaterial, passphrase: String): PassphraseEnvelope {
        val salt = PassphraseKdf.newSalt()
        val derivedKey = PassphraseKdf.deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, derivedKey)

        val ciphertext = cipher.doFinal(WrappedKeyMaterialCodec.encode(inner))
        return PassphraseEnvelope(ciphertext = ciphertext, iv = cipher.iv, salt = salt)
    }

    fun unwrap(envelope: PassphraseEnvelope, passphrase: String): WrappedKeyMaterial {
        val derivedKey = PassphraseKdf.deriveKey(passphrase, envelope.salt)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
                Cipher.DECRYPT_MODE,
                derivedKey,
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, envelope.iv)
        )

        val plaintext = cipher.doFinal(envelope.ciphertext)
        return WrappedKeyMaterialCodec.decode(plaintext)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}

data class PassphraseEnvelope(val ciphertext: ByteArray, val iv: ByteArray, val salt: ByteArray)
