// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/Contact.kt

package com.vaultboard.coredomain.model

/**
 * Contacto completo, con su clave pública. Solo lo cargan los flujos que la necesitan
 * (cifrado/descifrado); las listas usan [ContactSummary].
 *
 * [id] = 0 significa "todavía no persistido".
 */
class Contact(
    val id: Long = 0,
    val name: String,
    val publicKey: ByteArray,
    val fingerprint: String,
    val ratchetMode: RatchetMode = RatchetMode.SYMMETRIC,
    /** El usuario comparó el código de seguridad con esta persona (definitions.md §4). */
    val verified: Boolean = false,
    /** Resumen de su clave ML-KEM; solo en contactos post-cuánticos. */
    val kemKeyHash: ByteArray? = null
) {
    fun summary(): ContactSummary = ContactSummary(id, name, ratchetMode, verified)

    override fun equals(other: Any?): Boolean =
        other is Contact &&
            id == other.id &&
            name == other.name &&
            publicKey.contentEquals(other.publicKey) &&
            fingerprint == other.fingerprint &&
            ratchetMode == other.ratchetMode &&
            verified == other.verified &&
            kemKeyHash.contentEquals(other.kemKeyHash)

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + publicKey.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + ratchetMode.hashCode()
        result = 31 * result + verified.hashCode()
        result = 31 * result + kemKeyHash.contentHashCode()
        return result
    }

    override fun toString(): String = "Contact(id=$id, name=$name, ratchetMode=$ratchetMode)"
}

/** Proyección liviana para listas y selectores: nada sensible. */
data class ContactSummary(
    val id: Long,
    val name: String,
    val ratchetMode: RatchetMode,
    val verified: Boolean
)
