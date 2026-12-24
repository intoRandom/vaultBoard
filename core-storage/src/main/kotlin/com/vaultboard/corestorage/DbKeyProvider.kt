// core-storage/src/main/kotlin/com/vaultboard/corestorage/DbKeyProvider.kt

package com.vaultboard.corestorage

import com.vaultboard.corecrypto.secureRandomBytes
import com.vaultboard.corekeystore.IdentityKeystoreWrapper
import com.vaultboard.corekeystore.WrappedKeyMaterial
import javax.crypto.Cipher

/**
 * Generates and wraps the symmetric DB_KEY used to unlock SQLCipher.
 *
 * DB_KEY is independent from the X25519 identity (see docs section on envelope encryption): it
 * never changes across passphrase/level changes, only its wrapping does. Raw DB_KEY bytes exist
 * only transiently in memory during setup or unlock — never persisted unwrapped.
 */
class DbKeyProvider(
        private val wrapper: IdentityKeystoreWrapper =
                IdentityKeystoreWrapper(DB_WRAPPING_KEY_ALIAS)
) {

    fun ensureFreshWrappingKey() {
        wrapper.ensureFreshWrappingKey()
    }

    /**
     * Called once during setup. Returns the raw key (for verification/testing) alongside the wrapped
     * material to persist.
     */
    fun generateAndWrap(authenticatedCipher: Cipher): Pair<ByteArray, WrappedKeyMaterial> {
        val rawDbKey = secureRandomBytes(DB_KEY_SIZE_BYTES)
        val wrapped = wrapper.finishWrap(authenticatedCipher, rawDbKey)
        return rawDbKey to wrapped
    }

    /** Called on every unlock. Returns raw DB_KEY bytes for a single, transient use. */
    fun unwrap(authenticatedCipher: Cipher, wrapped: WrappedKeyMaterial): ByteArray {
        return wrapper.finishUnwrap(authenticatedCipher, wrapped.ciphertext)
    }

    fun createEncryptCipher(): Cipher = wrapper.createEncryptCipher()

    fun createDecryptCipher(iv: ByteArray): Cipher = wrapper.createDecryptCipher(iv)

    companion object {
        const val DB_WRAPPING_KEY_ALIAS = "vaultboard_db_wrapping_key"
        const val DB_KEY_SIZE_BYTES = 32
    }
}
