// core-domain/src/main/kotlin/com/securekeyboard/coredomain/model/RatchetState.kt

package com.securekeyboard.coredomain.model

/**
 * Estado persistido de las dos cadenas (envío/recepción) de un contacto. Inmutable: cada paso
 * del ratchet produce un estado nuevo que el caller persiste.
 */
class RatchetState(
    val contactId: Long,
    val chainKeySend: ByteArray,
    val chainKeyReceive: ByteArray,
    val counterSend: Long = 0,
    val counterReceive: Long = 0
) {
    fun copy(
        chainKeySend: ByteArray = this.chainKeySend,
        chainKeyReceive: ByteArray = this.chainKeyReceive,
        counterSend: Long = this.counterSend,
        counterReceive: Long = this.counterReceive
    ) = RatchetState(contactId, chainKeySend, chainKeyReceive, counterSend, counterReceive)

    override fun equals(other: Any?): Boolean =
        other is RatchetState &&
            contactId == other.contactId &&
            chainKeySend.contentEquals(other.chainKeySend) &&
            chainKeyReceive.contentEquals(other.chainKeyReceive) &&
            counterSend == other.counterSend &&
            counterReceive == other.counterReceive

    override fun hashCode(): Int {
        var result = contactId.hashCode()
        result = 31 * result + chainKeySend.contentHashCode()
        result = 31 * result + chainKeyReceive.contentHashCode()
        result = 31 * result + counterSend.hashCode()
        result = 31 * result + counterReceive.hashCode()
        return result
    }

    override fun toString(): String =
        "RatchetState(contactId=$contactId, counterSend=$counterSend, counterReceive=$counterReceive)"
}
