// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/ratchet/RatchetStrategy.kt

package com.vaultboard.coremessaging.ratchet

import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState

/**
 * A protection mode (docs/design.md §4). To add a new one (Double
 * Ratchet): add its value to RatchetMode, implement this interface and register it in
 * MessageEngine. Nothing else changes.
 */
interface RatchetStrategy {
    val mode: RatchetMode

    /** How a message relates to this conversation, or null if it does not belong to it. */
    fun locate(state: RatchetState, tag: ByteArray, nonce: ByteArray, maskedCounter: Long): Located?

    /** Advances the sending chain one step. */
    fun sendStep(state: RatchetState, nonce: ByteArray): SendStep

    /** Key of the message at [position], which [locate] returned as [Located.Readable]. */
    fun receiveStep(state: RatchetState, position: Long): ReceiveStep
}

sealed interface Located {
    data class Readable(val position: Long) : Located

    /** Encrypted by this same device. */
    data object Own : Located

    /** Its key was already used, or discarded for being old. */
    data object AlreadyRead : Located

    /** Too far ahead of what has been received. */
    data object OutOfSync : Located
}

/** Single-use key, identification data and the state to persist. */
class SendStep(
    val messageKey: ByteArray,
    val tag: ByteArray,
    val maskedCounter: Long,
    val nextState: RatchetState
)

class ReceiveStep(val messageKey: ByteArray, val nextState: RatchetState)
