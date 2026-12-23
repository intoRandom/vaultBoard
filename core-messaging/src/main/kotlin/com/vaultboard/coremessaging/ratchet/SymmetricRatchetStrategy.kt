// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/ratchet/SymmetricRatchetStrategy.kt

package com.vaultboard.coremessaging.ratchet

import com.vaultboard.corecrypto.MessageLocator
import com.vaultboard.corecrypto.SymmetricRatchet
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SkippedKey

/**
 * Ratchet simétrico (definitions.md §4.1). Lo usan los tipos Standard y Post-quantum, que solo se
 * diferencian en cómo se acordaron las claves iniciales. Identificar un mensaje no depende de la cadena; solo
 * descifrarlo la avanza. Las claves de los mensajes que faltan se guardan por si llegan más tarde.
 */
class SymmetricRatchetStrategy(override val mode: RatchetMode) : RatchetStrategy {

    companion object {
        /** Mensajes perdidos o sin enviar seguidos que se toleran antes de pedir renovar el contacto. */
        const val MAX_SKIP = 1_000L

        /** Al superarlo se descartan las más antiguas. */
        const val MAX_STORED_KEYS = 100
    }

    override fun locate(state: RatchetState, tag: ByteArray, nonce: ByteArray, maskedCounter: Long): Located? {
        val position = MessageLocator.locate(state.tagKeyReceive, tag, nonce, maskedCounter)
            ?: return Located.Own.takeIf {
                MessageLocator.locate(state.tagKeySend, tag, nonce, maskedCounter) != null
            }
        return when {
            position - state.counterReceive > MAX_SKIP -> Located.OutOfSync
            position >= state.counterReceive -> Located.Readable(position)
            state.skippedKeys.any { it.position == position } -> Located.Readable(position)
            else -> Located.AlreadyRead
        }
    }

    override fun sendStep(state: RatchetState, nonce: ByteArray): SendStep {
        val ratchet = SymmetricRatchet(state.chainKeySend)
        val messageKey = ratchet.advance()
        return SendStep(
            messageKey = messageKey,
            tag = MessageLocator.tag(state.tagKeySend, state.counterSend),
            maskedCounter = MessageLocator.mask(state.tagKeySend, nonce, state.counterSend),
            nextState = state.copy(chainKeySend = ratchet.currentChainKey(), counterSend = state.counterSend + 1)
        )
    }

    override fun receiveStep(state: RatchetState, position: Long): ReceiveStep {
        if (position < state.counterReceive) {
            val stored = state.skippedKeys.first { it.position == position }
            return ReceiveStep(stored.messageKey.copyOf(), state.copy(skippedKeys = state.skippedKeys - stored))
        }
        require(position - state.counterReceive <= MAX_SKIP) { "Mensaje fuera de la ventana" }

        val ratchet = SymmetricRatchet(state.chainKeyReceive)
        val skipped = (state.counterReceive until position).map { SkippedKey(it, ratchet.advance()) }
        val messageKey = ratchet.advance()
        return ReceiveStep(
            messageKey,
            state.copy(
                chainKeyReceive = ratchet.currentChainKey(),
                counterReceive = position + 1,
                skippedKeys = (state.skippedKeys + skipped).takeLast(MAX_STORED_KEYS)
            )
        )
    }
}
