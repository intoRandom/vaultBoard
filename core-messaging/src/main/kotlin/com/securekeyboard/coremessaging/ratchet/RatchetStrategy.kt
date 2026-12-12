// core-messaging/src/main/kotlin/com/securekeyboard/coremessaging/ratchet/RatchetStrategy.kt

package com.securekeyboard.coremessaging.ratchet

import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.RatchetMode
import com.securekeyboard.coredomain.model.RatchetState

/**
 * Un modo de protección (definitions.md §3). Para agregar uno nuevo ("sin ratchet", Double
 * Ratchet): agregar su valor en RatchetMode, implementar esta interfaz y registrarla en el
 * MessageEngine. Nada más cambia.
 */
interface RatchetStrategy {
    val mode: RatchetMode

    /** Routing tag que debería traer el próximo mensaje entrante de [contact], o null si no se puede derivar. */
    fun expectedIncomingTag(contact: Contact, state: RatchetState?): ByteArray?

    /** Avanza la cadena de envío un paso. */
    fun sendStep(contact: Contact, state: RatchetState): RatchetStep

    /** Avanza la cadena de recepción un paso. */
    fun receiveStep(contact: Contact, state: RatchetState): RatchetStep
}

/** Resultado de un paso: clave de mensaje de un solo uso, routing tag y el estado a persistir. */
class RatchetStep(
    val messageKey: ByteArray,
    val routingTag: ByteArray,
    val nextState: RatchetState
)
