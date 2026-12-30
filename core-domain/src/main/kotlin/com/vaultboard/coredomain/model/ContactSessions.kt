// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/ContactSessions.kt

package com.vaultboard.coredomain.model

import com.vaultboard.coredomain.repository.RatchetStateRepository

/**
 * Sesiones con un contacto, de la más antigua a la más nueva. Son dos mientras se renueva: la anterior se
 * conserva hasta que llega un mensaje con la nueva, por si la invitación era falsa o el intercambio no se
 * terminó (definitions.md §4.1). Se puede leer con cualquiera de ellas.
 */
class ContactSessions(val all: List<RatchetState>) {
    init {
        require(all.isNotEmpty()) { "Contacto sin sesión" }
    }

    /** La más nueva que se sabe que tiene también el contacto. */
    internal val confirmed: RatchetState? get() = all.lastOrNull { !it.unconfirmed }

    /** Con la que se escribe. */
    val sending: RatchetState get() = confirmed ?: all.last()

    /** Hay una renovación sin terminar: se conserva la sesión anterior. */
    val renewing: Boolean get() = all.size > 1

    /** La respuesta ya dada a la invitación [code], o null si no se respondió. */
    fun responseTo(code: ByteArray): ByteArray? = all.firstNotNullOfOrNull { it.answered?.responseTo(code) }
}

/** Guarda una sesión nueva. De las que había solo conserva la confirmada. */
suspend fun RatchetStateRepository.renew(state: RatchetState) {
    getByContactId(state.contactId)?.let { sessions ->
        val kept = sessions.confirmed
        sessions.all.filter { it !== kept }.forEach { delete(it.id) }
    }
    save(state)
}

/** Guarda el avance tras leer un mensaje. Si llegó con la sesión más nueva, las anteriores ya no hacen falta. */
suspend fun RatchetStateRepository.saveReceived(state: RatchetState) {
    save(state)
    val sessions = getByContactId(state.contactId)?.all ?: return
    if (sessions.last().id == state.id) sessions.dropLast(1).forEach { delete(it.id) }
}
