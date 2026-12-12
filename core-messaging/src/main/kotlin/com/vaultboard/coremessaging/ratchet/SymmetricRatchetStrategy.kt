// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/ratchet/SymmetricRatchetStrategy.kt

package com.vaultboard.coremessaging.ratchet

import com.vaultboard.corecrypto.RoutingTag
import com.vaultboard.corecrypto.SymmetricRatchet
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState

/**
 * RATCHET_MODE_SYMMETRIC: el routing tag se deriva de la chain key ANTES de avanzar
 * (definitions.md §3, RoutingTag), luego la cadena avanza y produce la message key.
 */
object SymmetricRatchetStrategy : RatchetStrategy {

    override val mode = RatchetMode.SYMMETRIC

    override fun expectedIncomingTag(contact: Contact, state: RatchetState?): ByteArray? =
        state?.let { RoutingTag.derive(it.chainKeyReceive) }

    override fun sendStep(contact: Contact, state: RatchetState): RatchetStep {
        val (messageKey, tag, nextChainKey) = step(state.chainKeySend)
        return RatchetStep(
            messageKey = messageKey,
            routingTag = tag,
            nextState = state.copy(chainKeySend = nextChainKey, counterSend = state.counterSend + 1)
        )
    }

    override fun receiveStep(contact: Contact, state: RatchetState): RatchetStep {
        val (messageKey, tag, nextChainKey) = step(state.chainKeyReceive)
        return RatchetStep(
            messageKey = messageKey,
            routingTag = tag,
            nextState = state.copy(chainKeyReceive = nextChainKey, counterReceive = state.counterReceive + 1)
        )
    }

    private fun step(chainKey: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        val ratchet = SymmetricRatchet(chainKey)
        val tag = RoutingTag.derive(ratchet.currentChainKey())
        val messageKey = ratchet.advance()
        return Triple(messageKey, tag, ratchet.currentChainKey())
    }
}
