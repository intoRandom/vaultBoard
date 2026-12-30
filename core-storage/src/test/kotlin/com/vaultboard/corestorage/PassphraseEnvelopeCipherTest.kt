// core-storage/src/test/kotlin/com/vaultboard/corestorage/PassphraseEnvelopeCipherTest.kt

package com.vaultboard.corestorage

import com.vaultboard.corekeystore.DeviceSecret
import com.vaultboard.corekeystore.WrappedKeyMaterial
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PassphraseEnvelopeCipherTest {

    /** One phone: the real Keystore only exists on a device. */
    private class Phone : DeviceSecret {
        private var secret: ByteArray? = null
        override fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray {
            if (createIfMissing && secret == null) secret = Random.nextBytes(32)
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(checkNotNull(secret), "HmacSHA256")) }
            return mac.doFinal(key)
        }
    }

    private val envelope = PassphraseEnvelopeCipher(Phone())

    private fun fakeInner(): WrappedKeyMaterial =
            WrappedKeyMaterial(
                    ciphertext = ByteArray(48) { it.toByte() },
                    iv = ByteArray(12) { (it * 2).toByte() }
            )

    @Test
    fun wrap_thenUnwrap_withEmptyPassphrase_roundTrips() = runBlocking<Unit> {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "")
        val unwrapped = envelope.unwrap(wrapped, passphrase = "")

        assertArrayEquals(inner.ciphertext, unwrapped.ciphertext)
        assertArrayEquals(inner.iv, unwrapped.iv)
    }

    @Test
    fun wrap_thenUnwrap_withRealPassphrase_roundTrips() = runBlocking<Unit> {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "correct horse battery staple")
        val unwrapped = envelope.unwrap(wrapped, passphrase = "correct horse battery staple")

        assertArrayEquals(inner.ciphertext, unwrapped.ciphertext)
        assertArrayEquals(inner.iv, unwrapped.iv)
    }

    @Test
    fun unwrap_withWrongPassphrase_fails() = runBlocking<Unit> {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "correct horse battery staple")

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            runBlocking { envelope.unwrap(wrapped, passphrase = "wrong passphrase") }
        }
    }

    @Test
    fun wrap_producesDifferentSaltAndCiphertextEachTime() = runBlocking<Unit> {
        val inner = fakeInner()
        val first = envelope.wrap(inner, passphrase = "same passphrase")
        val second = envelope.wrap(inner, passphrase = "same passphrase")

        assertFalse(first.salt.contentEquals(second.salt))
        assertFalse(first.ciphertext.contentEquals(second.ciphertext))
    }

    @Test
    fun wrap_withEmptyPassphrase_isNotUsableWithRealPassphrase() = runBlocking<Unit> {
        val inner = fakeInner()
        envelope.wrap(inner, passphrase = "some passphrase") // the phone already has its key
        val wrapped = envelope.wrap(inner, passphrase = "")

        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            runBlocking { envelope.unwrap(wrapped, passphrase = "some passphrase") }
        }
    }

    @Test
    fun emptyPassphrase_storesKeyAndUnwrapsWithoutDerivingAgain() = runBlocking<Unit> {
        val inner = fakeInner()
        val wrapped = envelope.wrap(inner, passphrase = "")

        // With another salt, deriving again would fail: it can only work with the stored key.
        val unwrapped = envelope.unwrap(wrapped.copy(salt = ByteArray(16)), passphrase = "")
        assertArrayEquals(inner.ciphertext, unwrapped.ciphertext)
    }

    @Test
    fun realPassphrase_neverKeepsDerivedKey() = runBlocking<Unit> {
        assertNull(envelope.wrap(fakeInner(), passphrase = "correct horse battery staple").emptyPassphraseKey)
    }

    @Test
    fun precompute_completesOldLowEnvelope() = runBlocking<Unit> {
        val wrapped = envelope.wrap(fakeInner(), passphrase = "")
        val completed = envelope.precomputeEmptyPassphraseKey(wrapped.copy(emptyPassphraseKey = null))
        assertArrayEquals(wrapped.emptyPassphraseKey, completed.emptyPassphraseKey)
    }

    /** Copying the data to another machine is useless even with the correct passphrase. */
    @Test
    fun realPassphrase_onlyOpensOnTheSamePhone() = runBlocking<Unit> {
        val wrapped = envelope.wrap(fakeInner(), passphrase = "correct horse battery staple")
        val other = PassphraseEnvelopeCipher(Phone().also { it.bind(ByteArray(32), createIfMissing = true) })
        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            runBlocking { other.unwrap(wrapped, passphrase = "correct horse battery staple") }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { PassphraseEnvelopeCipher(Phone()).unwrap(wrapped, passphrase = "correct horse battery staple") }
        }
    }

    @Test
    fun emptyPassphrase_doesNotUseTheDeviceSecret() = runBlocking<Unit> {
        val unused = PassphraseEnvelopeCipher(object : DeviceSecret {
            override fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray = error("not used in Low")
        })
        assertArrayEquals(fakeInner().iv, unused.unwrap(unused.wrap(fakeInner(), ""), "").iv)
    }
}
