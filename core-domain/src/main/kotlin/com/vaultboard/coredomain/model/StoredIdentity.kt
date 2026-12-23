// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/StoredIdentity.kt

package com.vaultboard.coredomain.model

/**
 * Par de claves local (X25519 o ML-KEM) tal como se persiste: clave pública en claro + clave privada con doble
 * envoltura (definitions.md §4.1). Este tipo nunca contiene la clave privada en claro.
 *
 * inner*    = capa Keystore (sin auth requerida)
 * envelope* = capa passphrase (Argon2id + AEAD) sobre la capa inner
 */
class StoredIdentity(
    val publicKey: ByteArray,
    val innerCiphertext: ByteArray,
    val innerIv: ByteArray,
    val envelopeCiphertext: ByteArray,
    val envelopeIv: ByteArray,
    val envelopeSalt: ByteArray
) {
    fun withEnvelope(ciphertext: ByteArray, iv: ByteArray, salt: ByteArray) =
        StoredIdentity(publicKey, innerCiphertext, innerIv, ciphertext, iv, salt)

    override fun toString(): String = "StoredIdentity(<redacted>)"
}
