// core-keystore/src/main/kotlin/com/vaultboard/corekeystore/DeviceSecret.kt

package com.vaultboard.corekeystore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac

/** Ata una clave derivada de la passphrase a este teléfono: sin él no se puede comprobar ninguna. */
interface DeviceSecret {
    /** [createIfMissing]: solo al proteger algo nuevo. Si falta al abrir, lanza: otra clave no serviría. */
    fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray
}

/**
 * Clave HMAC de Android Keystore, que no se puede extraer. No pide autenticación: la passphrase se comprueba
 * antes de la huella. Nunca se reemplaza ni se borra, porque lo ya protegido con ella no se podría abrir.
 */
class KeystoreDeviceSecret(private val keyAlias: String = PASSPHRASE_KEY_ALIAS) : DeviceSecret {

    override fun bind(key: ByteArray, createIfMissing: Boolean): ByteArray = synchronized(lock) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (createIfMissing && !keyStore.containsAlias(keyAlias)) create()
        val secret = checkNotNull(keyStore.getKey(keyAlias, null)) { "Falta la clave '$keyAlias'" }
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

        /** Crearla dos veces a la vez dejaría inservible la primera. */
        val lock = Any()
    }
}
