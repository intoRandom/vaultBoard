// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/ratchet/RatchetStrategy.kt

package com.vaultboard.coremessaging.ratchet

import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState

/**
 * Un modo de protección (definitions.md §4). Para agregar uno nuevo ("sin ratchet", Double
 * Ratchet): agregar su valor en RatchetMode, implementar esta interfaz y registrarla en el
 * MessageEngine. Nada más cambia.
 */
interface RatchetStrategy {
    val mode: RatchetMode

    /** Qué relación tiene un mensaje con esta conversación, o null si no es de ella. */
    fun locate(state: RatchetState, tag: ByteArray, nonce: ByteArray, maskedCounter: Long): Located?

    /** Avanza la cadena de envío un paso. */
    fun sendStep(state: RatchetState, nonce: ByteArray): SendStep

    /** Clave del mensaje en [position], que [locate] devolvió como [Located.Readable]. */
    fun receiveStep(state: RatchetState, position: Long): ReceiveStep
}

sealed interface Located {
    data class Readable(val position: Long) : Located

    /** Lo cifró este mismo dispositivo. */
    data object Own : Located

    /** Su clave ya se usó o se descartó por antigua. */
    data object AlreadyRead : Located

    /** Demasiado adelantado respecto a lo recibido. */
    data object OutOfSync : Located
}

/** Clave de un solo uso, datos de identificación y el estado a persistir. */
class SendStep(
    val messageKey: ByteArray,
    val tag: ByteArray,
    val maskedCounter: Long,
    val nextState: RatchetState
)

class ReceiveStep(val messageKey: ByteArray, val nextState: RatchetState)
