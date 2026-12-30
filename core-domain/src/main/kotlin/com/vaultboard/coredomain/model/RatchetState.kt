// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/RatchetState.kt

package com.vaultboard.coredomain.model

/**
 * Persisted state of the session with a contact. Immutable: each ratchet step produces a new state
 * that the caller persists.
 *
 * counterSend / counterReceive are the next position of each chain. tagKey* identify messages and
 * don't change during the session. [skippedKeys] are the keys of messages that have not arrived yet.
 * [answered] only exists if the session was born from answering an invitation. [id] = 0 means "not persisted
 * yet"; a newer session has a higher id.
 */
class RatchetState(
    val contactId: Long,
    val chainKeySend: ByteArray,
    val chainKeyReceive: ByteArray,
    val tagKeySend: ByteArray,
    val tagKeyReceive: ByteArray,
    val counterSend: Long = 0,
    val counterReceive: Long = 0,
    val skippedKeys: List<SkippedKey> = emptyList(),
    val answered: AnsweredInvitation? = null,
    val id: Long = 0
) {
    /**
     * Born from answering an invitation, and nothing has arrived yet. The first message proves that the
     * inviter accepted the response and, therefore, that nobody changed the invitation.
     */
    val unconfirmed: Boolean get() = answered != null && counterReceive == 0L

    fun copy(
        chainKeySend: ByteArray = this.chainKeySend,
        chainKeyReceive: ByteArray = this.chainKeyReceive,
        counterSend: Long = this.counterSend,
        counterReceive: Long = this.counterReceive,
        skippedKeys: List<SkippedKey> = this.skippedKeys
    ) = RatchetState(
        contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive, skippedKeys,
        answered, id
    )

    override fun toString(): String =
        "RatchetState(contactId=$contactId, counterSend=$counterSend, counterReceive=$counterReceive, " +
            "skipped=${skippedKeys.size})"
}

/**
 * The invitation the current session was born from and the QR it was answered with. Allows repeating the
 * same response if it was lost before being sent, without creating another session.
 */
class AnsweredInvitation(
    /** Changes if any part of the invitation changes. */
    val code: ByteArray,
    val response: ByteArray
) {
    /** The response already given to this invitation, or null if it is another one. */
    fun responseTo(code: ByteArray): ByteArray? = response.takeIf { this.code.contentEquals(code) }
}

/** Key of a skipped message; deleted once used. */
class SkippedKey(val position: Long, val messageKey: ByteArray) {
    override fun toString(): String = "SkippedKey(position=$position)"
}
