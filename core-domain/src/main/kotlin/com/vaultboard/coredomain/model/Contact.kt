// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/Contact.kt

package com.vaultboard.coredomain.model

/**
 * Full contact, with its public key. Loaded only by the flows that need the key
 * (encryption/decryption); lists use [ContactSummary].
 *
 * [id] = 0 means "not persisted yet".
 */
class Contact(
    val id: Long = 0,
    val name: String,
    val publicKey: ByteArray,
    val fingerprint: String,
    val ratchetMode: RatchetMode = RatchetMode.SYMMETRIC,
    /** The user compared the security code with this person (docs/design.md §4). */
    val verified: Boolean = false
) {
    fun summary(): ContactSummary = ContactSummary(id, name, ratchetMode, verified)

    override fun equals(other: Any?): Boolean =
        other is Contact &&
            id == other.id &&
            name == other.name &&
            publicKey.contentEquals(other.publicKey) &&
            fingerprint == other.fingerprint &&
            ratchetMode == other.ratchetMode &&
            verified == other.verified

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + publicKey.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + ratchetMode.hashCode()
        result = 31 * result + verified.hashCode()
        return result
    }

    override fun toString(): String = "Contact(id=$id, name=$name, ratchetMode=$ratchetMode)"
}

/** Lightweight projection for lists and selectors: nothing sensitive. */
data class ContactSummary(
    val id: Long,
    val name: String,
    val ratchetMode: RatchetMode,
    val verified: Boolean
)
