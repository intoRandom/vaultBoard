// core-storage/src/androidTest/kotlin/com/vaultboard/corestorage/DbKeyProviderTest.kt

package com.vaultboard.corestorage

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
                    wrapper = com.vaultboard.corekeystore.IdentityKeystoreWrapper(testAlias)
            )

    @After
    fun cleanup() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(testAlias)) {
            keyStore.deleteEntry(testAlias)
        }
    }

    @Test
    fun ensureFreshWrappingKey_createsKeyInAndroidKeyStore() {
        provider.ensureFreshWrappingKey()

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(testAlias))
    }

    @Test
    fun ensureFreshWrappingKey_replacesAnExistingKey() {
        provider.ensureFreshWrappingKey()
        provider.ensureFreshWrappingKey()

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
        provider.ensureFreshWrappingKey()

        var failedAsExpected = false
        try {
            provider.generateAndWrap(provider.createEncryptCipher())
        } catch (e: android.security.keystore.UserNotAuthenticatedException) {
            failedAsExpected = true
        } catch (e: javax.crypto.IllegalBlockSizeException) {
            failedAsExpected = true
        }

        assertTrue(
                "Expected generateAndWrap() to fail without recent authentication",
                failedAsExpected
        )
    }
}
