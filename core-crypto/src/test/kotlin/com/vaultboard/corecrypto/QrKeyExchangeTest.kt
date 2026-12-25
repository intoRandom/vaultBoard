package com.vaultboard.corecrypto

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QrKeyExchangeTest {

    private class Person {
        val identity = IdentityGenerator.generateIdentity()
        val ephemeral = IdentityGenerator.generateIdentity()
        fun local(identity: ByteArray = this.identity.privateKey, ephemeral: ByteArray = this.ephemeral.privateKey) =
            QrKeyExchange.LocalKeys(identity, ephemeral)
        val remote = QrKeyExchange.RemoteKeys(identity.publicKey, ephemeral.publicKey)
    }

    private val ana = Person()
    private val luis = Person()
    private val invitation = Random.nextBytes(75)
    private val response = Random.nextBytes(83)
    private val kemSecret = Random.nextBytes(32)

    private fun inviter(
        local: QrKeyExchange.LocalKeys = ana.local(), kem: ByteArray? = kemSecret,
        invitation: ByteArray = this.invitation, response: ByteArray = this.response
    ) = QrKeyExchange.asInviter(local, ana.identity.publicKey, luis.remote, kem, invitation, response)

    private fun responder(kem: ByteArray? = kemSecret) =
        QrKeyExchange.asResponder(luis.local(), luis.identity.publicKey, ana.remote, kem, invitation, response)

    @Test
    fun `both sides get the same crossed keys and seal`() {
        for (kem in listOf(null, kemSecret)) {
            val a = inviter(kem = kem)
            val b = responder(kem)
            assertArrayEquals(a.session.sendChainKey, b.session.receiveChainKey)
            assertArrayEquals(a.session.receiveChainKey, b.session.sendChainKey)
            assertArrayEquals(a.session.sendTagKey, b.session.receiveTagKey)
            assertArrayEquals(a.session.receiveTagKey, b.session.sendTagKey)
            assertTrue(QrKeyExchange.isSameSeal(a.seal, b.seal))
            assertEquals(16, a.seal.size)
        }
    }

    @Test
    fun `every private key, the ML-KEM secret and both codes matter`() {
        val other = Person()
        val variants = listOf(
            inviter(),
            inviter(local = ana.local(identity = other.identity.privateKey)),
            inviter(local = ana.local(ephemeral = other.ephemeral.privateKey)),
            inviter(kem = null),
            inviter(kem = Random.nextBytes(32)),
            inviter(invitation = invitation.copyOf().also { it[70]++ }),
            inviter(response = response.copyOf().also { it[40]++ })
        )
        assertEquals(variants.size, variants.map { it.seal.toList() }.distinct().size)
        assertEquals(variants.size, variants.map { it.session.sendChainKey.toList() }.distinct().size)
        assertFalse(QrKeyExchange.isSameSeal(variants[0].seal, variants[1].seal))
    }

    /** Una clave pública de orden bajo daría un secreto conocido por cualquiera. */
    @Test
    fun `a weak public key is refused`() {
        val weak = QrKeyExchange.RemoteKeys(luis.identity.publicKey, ByteArray(32))
        assertThrows<IllegalStateException> {
            QrKeyExchange.asInviter(ana.local(), ana.identity.publicKey, weak, null, invitation, response)
        }
    }

    @Test
    fun `any change makes it another invitation`() {
        val id = QrKeyExchange.invitationId(invitation)
        assertEquals(16, id.size)
        assertArrayEquals(id, QrKeyExchange.invitationId(invitation.copyOf()))
        assertFalse(id.contentEquals(QrKeyExchange.invitationId(invitation.copyOf().also { it[74]++ })))
    }
}
