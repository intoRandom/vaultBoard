// core-keystore/src/main/kotlin/com/vaultboard/corekeystore/DeviceSecret.kt

package com.vaultboard.corekeystore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac

/** Binds a key derived from the passphrase to this phone: without it, no passphrase can be checked. */
interface DeviceSecret {
    /** [createIfMissing]: only when protecting something new. If missing when opening, it throws: another key would be useless. */
    fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray
}

/**
 * Android Keystore HMAC key, which cannot be extracted. It does not require authentication: the passphrase is
 * checked before the fingerprint. It is never replaced or deleted, because what it protects could not be opened.
 */
class KeystoreDeviceSecret(private val keyAlias: String = PASSPHRASE_KEY_ALIAS) : DeviceSecret {

    override fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray = synchronized(lock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (createIfMissing && !keyStore.containsAlias(keyAlias)) create()
        val secret = checkNotNull(keyStore.getKey(keyAlias, null)) { "Missing key '$keyAlias'" }
        Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).run {
            init(secret)
            doFinal(key)
        }
    }

    private fun create() {
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE).run {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val PASSPHRASE_KEY_ALIAS = "vaultboard_passphrase_key"

        /** Creating it twice at the same time would make the first one useless. */
        val lock = Any()
    }
}
