// core-storage/src/test/kotlin/com/securekeyboard/corestorage/PassphraseEnvelopeCipherTest.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.WrappedKeyMaterial
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PassphraseEnvelopeCipherTest {

    private val envelope = PassphraseEnvelopeCipher()

    private fun fakeInner(): WrappedKeyMaterial =
            WrappedKeyMaterial(
                    ciphertext = ByteArray(48) { it.toByte() },
                    iv = ByteArray(12) { (it * 2).toByte() }
            )

    @Test
    fun wrap_thenUnwrap_withEmptyPassphrase_roundTrips() {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "")
        val unwrapped = envelope.unwrap(wrapped, passphrase = "")

        assertArrayEquals(inner.ciphertext, unwrapped.ciphertext)
        assertArrayEquals(inner.iv, unwrapped.iv)
    }

    @Test
    fun wrap_thenUnwrap_withRealPassphrase_roundTrips() {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "correct horse battery staple")
        val unwrapped = envelope.unwrap(wrapped, passphrase = "correct horse battery staple")

        assertArrayEquals(inner.ciphertext, unwrapped.ciphertext)
        assertArrayEquals(inner.iv, unwrapped.iv)
    }

    @Test
    fun unwrap_withWrongPassphrase_fails() {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "correct horse battery staple")

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            envelope.unwrap(wrapped, passphrase = "wrong passphrase")
        }
    }

    @Test
    fun wrap_producesDifferentSaltAndCiphertextEachTime() {
        val inner = fakeInner()
        val first = envelope.wrap(inner, passphrase = "same passphrase")
        val second = envelope.wrap(inner, passphrase = "same passphrase")

        assertFalse(first.salt.contentEquals(second.salt))
        assertFalse(first.ciphertext.contentEquals(second.ciphertext))
    }

    @Test
    fun wrap_withEmptyPassphrase_isNotUsableWithRealPassphrase() {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "")

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            envelope.unwrap(wrapped, passphrase = "some passphrase")
        }
    }
}
