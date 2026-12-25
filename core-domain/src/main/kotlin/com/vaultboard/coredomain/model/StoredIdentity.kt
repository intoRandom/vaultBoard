// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/StoredIdentity.kt

package com.vaultboard.coredomain.model

/**
 * Par de claves local (X25519 o ML-KEM) tal como se persiste: clave pública en claro + clave privada con doble
 * envoltura (definitions.md §5.1). Este tipo nunca contiene la clave privada en claro.
 *
 * envelope* = capa passphrase (Argon2id + AEAD) sobre la capa Keystore. Esta última nunca se guarda
 * suelta: no exige autenticación, así que permitiría abrir la clave sin la passphrase.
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
