// core-keystore/src/androidTest/kotlin/com/vaultboard/corekeystore/IdentityKeystoreWrapperTest.kt

package com.vaultboard.corekeystore

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class IdentityKeystoreWrapperTest {

    private val testAlias = "test_identity_wrapping_key"
    private val wrapper = IdentityKeystoreWrapper(keyAlias = testAlias)

    @After
    fun cleanup() {
        wrapper.destroyWrappingKey()
    }

    @Test
    fun ensureWrappingKeyExists_createsKeyInAndroidKeyStore() {
        wrapper.ensureWrappingKeyExists()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))
    }

    @Test
    fun ensureWrappingKeyExists_isIdempotent() {
        wrapper.ensureWrappingKeyExists()
        wrapper.ensureWrappingKeyExists()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))
    }

    /**
     * Android is inconsistent across API levels/OEMs about which exception
     * surfaces when a Keystore key requiring fresh authentication is used
     * without it: it may be android.security.keystore.UserNotAuthenticatedException
     * directly, or it may be wrapped as javax.crypto.IllegalBlockSizeException
     * during cipher.doFinal(). Both indicate the same security-relevant
     * outcome: the operation is refused without recent authentication.
     */
    @Test
    fun wrap_withoutRecentAuthentication_fails() {
        wrapper.ensureWrappingKeyExists()

        val fakePrivateKey = ByteArray(32) { it.toByte() }

        var failedAsExpected = false
        try {
            wrapper.finishWrap(wrapper.createEncryptCipher(), fakePrivateKey)
        } catch (e: android.security.keystore.UserNotAuthenticatedException) {
            failedAsExpected = true
        } catch (e: javax.crypto.IllegalBlockSizeException) {
            failedAsExpected = true
        }

        assertTrue(
            "Expected finishWrap() to fail without recent authentication",
            failedAsExpected
        )
    }

    @Test
    fun destroyWrappingKey_removesAliasFromKeystore() {
        wrapper.ensureWrappingKeyExists()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))

        wrapper.destroyWrappingKey()

        assertTrue(!keyStore.containsAlias(testAlias))
    }
}