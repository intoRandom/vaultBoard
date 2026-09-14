// core-storage/src/main/kotlin/com/securekeyboard/corestorage/DbKeyProvider.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.IdentityKeystoreWrapper
import com.securekeyboard.corekeystore.WrappedKeyMaterial
import java.security.SecureRandom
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

    fun ensureWrappingKeyExists() {
        wrapper.ensureWrappingKeyExists()
    }

    fun ensureFreshWrappingKey() {
        wrapper.ensureFreshWrappingKey()
    }

    /**
     * Called once during setup. Returns the raw key (for verification/testing) alongside the wrapped
     * material to persist.
     */
    fun generateAndWrap(authenticatedCipher: Cipher): Pair<ByteArray, WrappedKeyMaterial> {
        val rawDbKey = ByteArray(DB_KEY_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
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
        const val DB_WRAPPING_KEY_ALIAS = "secure_keyboard_db_wrapping_key"
        const val DB_KEY_SIZE_BYTES = 32
    }

    /**
     * Convenience path with NO authentication gate — used only by automated instrumented tests to
     * assert the round-trip works. Not used by production UI code (production always goes through
     * BiometricUnlock).
     */
    fun generateAndWrapWithoutAuth(): Pair<ByteArray, WrappedKeyMaterial> {
        val rawDbKey = ByteArray(DB_KEY_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val wrapped = wrapper.wrap(rawDbKey)
        return rawDbKey to wrapped
    }

    fun destroyWrappingKey() {
        wrapper.destroyWrappingKey()
    }
}
