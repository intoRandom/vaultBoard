// core-storage/src/androidTest/kotlin/com/securekeyboard/corestorage/DbKeyProviderTest.kt

package com.securekeyboard.corestorage

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DbKeyProviderTest {

    private val testAlias = "test_db_wrapping_key"
    private val provider =
            DbKeyProvider(
                    wrapper = com.securekeyboard.corekeystore.IdentityKeystoreWrapper(testAlias)
            )

    @After
    fun cleanup() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(testAlias)) {
            keyStore.deleteEntry(testAlias)
        }
    }

    @Test
    fun ensureWrappingKeyExists_createsKeyInAndroidKeyStore() {
        provider.ensureWrappingKeyExists()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))
    }

    @Test
    fun ensureWrappingKeyExists_isIdempotent() {
        provider.ensureWrappingKeyExists()
        provider.ensureWrappingKeyExists()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))
    }

    /**
     * Same rationale as IdentityKeystoreWrapperTest: without a real BiometricPrompt authentication,
     * the Keystore refuses the operation. This confirms DB_KEY generation cannot bypass the gate
     * either.
     */
    @Test
    fun generateAndWrap_withoutRecentAuthentication_fails() {
        provider.ensureWrappingKeyExists()

        var failedAsExpected = false
        try {
            provider.generateAndWrapWithoutAuth()
        } catch (e: android.security.keystore.UserNotAuthenticatedException) {
            failedAsExpected = true
        } catch (e: javax.crypto.IllegalBlockSizeException) {
            failedAsExpected = true
        }

        assertTrue(
                "Expected generateAndWrapWithoutAuth() to fail without recent authentication",
                failedAsExpected
        )
    }
}
