// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/ContactSessions.kt

package com.vaultboard.coredomain.model

import com.vaultboard.coredomain.repository.RatchetStateRepository

/**
 * Sessions with a contact, from oldest to newest. There are two during a renewal: the previous one is kept
 * until a message arrives with the new one, in case the invitation was fake or the exchange was not
 * finished (docs/design.md §4.1). Messages can be read with either of them.
 */
class ContactSessions(val all: List<RatchetState>) {
    init {
        require(all.isNotEmpty()) { "Contact without a session" }
    }

    /** The newest one the contact is known to have too. */
    internal val confirmed: RatchetState? get() = all.lastOrNull { !it.unconfirmed }

    /** The one used for writing. */
    val sending: RatchetState get() = confirmed ?: all.last()

    /** There is an unfinished renewal: the previous session is kept. */
    val renewing: Boolean get() = all.size > 1

    /** The response already given to the invitation [code], or null if it was not answered. */
    fun responseTo(code: ByteArray): ByteArray? = all.firstNotNullOfOrNull { it.answered?.responseTo(code) }
}

/** Saves a new session. Of the existing ones, it keeps only the confirmed one. */
suspend fun RatchetStateRepository.renew(state: RatchetState) {
    getByContactId(state.contactId)?.let { sessions ->
        val kept = sessions.confirmed
        sessions.all.filter { it !== kept }.forEach { delete(it.id) }
    }
    save(state)
}

/** Saves the progress after reading a message. If it came with the newest session, the previous ones are no longer needed. */
suspend fun RatchetStateRepository.saveReceived(state: RatchetState) {
    save(state)
    val sessions = getByContactId(state.contactId)?.all ?: return
    if (sessions.last().id == state.id) sessions.dropLast(1).forEach { delete(it.id) }
}
