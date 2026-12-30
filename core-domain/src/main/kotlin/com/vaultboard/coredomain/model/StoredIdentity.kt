// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/StoredIdentity.kt

package com.vaultboard.coredomain.model

/**
 * Local key pair (X25519 or ML-KEM) as persisted: public key in the clear + private key with a double
 * wrapping (docs/design.md §5.1). This type never contains the private key in the clear.
 *
 * envelope* = passphrase layer (Argon2id + AEAD) over the Keystore layer. The latter is never stored
 * alone: it requires no authentication, so it would allow opening the key without the passphrase.
 */
class StoredIdentity(
    val publicKey: ByteArray,
    val envelopeCiphertext: ByteArray,
    val envelopeIv: ByteArray,
    val envelopeSalt: ByteArray
) {
    fun withEnvelope(ciphertext: ByteArray, iv: ByteArray, salt: ByteArray) =
        StoredIdentity(publicKey, ciphertext, iv, salt)

    override fun toString(): String = "StoredIdentity(<redacted>)"
}
