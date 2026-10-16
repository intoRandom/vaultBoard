// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/X25519KeyPair.kt
package com.securekeyboard.corecrypto

/**
 * Raw X25519 key material for one identity.
 *
 * This is intentionally a plain data holder, decoupled from *how* or *how many*
 * identities exist in the app. Callers (core-keystore / core-storage) decide
 * whether this represents "the" active identity, a revoked one, or a contact's
 * public key — this class makes no such assumption, to keep future key
 * rotation straightforward.
 *
 * The private key bytes should never be persisted in plaintext by any caller;
 * that responsibility belongs to core-keystore.
 */
data class X25519KeyPair(
    val privateKey: ByteArray,
    val publicKey: ByteArray
) {
    init {
        require(privateKey.size == X25519_KEY_SIZE_BYTES) {
            "X25519 private key must be $X25519_KEY_SIZE_BYTES bytes, got ${privateKey.size}"
        }
        require(publicKey.size == X25519_KEY_SIZE_BYTES) {
            "X25519 public key must be $X25519_KEY_SIZE_BYTES bytes, got ${publicKey.size}"
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is X25519KeyPair) return false
        return privateKey.contentEquals(other.privateKey) &&
            publicKey.contentEquals(other.publicKey)
    }

    override fun hashCode(): Int {
        var result = privateKey.contentHashCode()
        result = 31 * result + publicKey.contentHashCode()
        return result
    }

    companion object {
        const val X25519_KEY_SIZE_BYTES = 32
    }
}