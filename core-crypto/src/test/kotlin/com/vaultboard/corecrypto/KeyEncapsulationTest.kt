package com.vaultboard.corecrypto

import org.bouncycastle.crypto.digests.SHAKEDigest
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters
import java.security.SecureRandom
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class KeyEncapsulationTest {

    @Test
    fun `both sides obtain the same secret`() {
        val keys = KeyEncapsulation.generateKeyPair()
        val sent = KeyEncapsulation.encapsulate(keys.publicKey)
        assertEquals(KeyEncapsulation.PUBLIC_KEY_SIZE, keys.publicKey.size)
        assertEquals(KeyEncapsulation.CIPHERTEXT_SIZE, sent.ciphertext.size)
        assertArrayEquals(sent.secret, KeyEncapsulation.decapsulate(keys.privateKey, sent.ciphertext))
    }

    @Test
    fun `an altered ciphertext or another key gives another secret`() {
        val keys = KeyEncapsulation.generateKeyPair()
        val sent = KeyEncapsulation.encapsulate(keys.publicKey)
        val altered = sent.ciphertext.copyOf().also { it[0] = (it[0] + 1).toByte() }
        assertFalse(sent.secret.contentEquals(KeyEncapsulation.decapsulate(keys.privateKey, altered)))
        val other = KeyEncapsulation.generateKeyPair()
        assertFalse(sent.secret.contentEquals(KeyEncapsulation.decapsulate(other.privateKey, sent.ciphertext)))
    }

    @Test
    fun `malformed public keys are rejected`() {
        assertThrows<IllegalArgumentException> { KeyEncapsulation.encapsulate(ByteArray(1184) { -1 }) }
        assertThrows<IllegalArgumentException> { KeyEncapsulation.encapsulate(ByteArray(100)) }
    }

    /**
     * Vector acumulado de C2SP/CCTV para ML-KEM-768 (100 iteraciones), el mismo que comprueban otras
     * bibliotecas: claves, cifrados, secretos y rechazo implícito resumidos en un hash.
     */
    @Test
    fun `matches the accumulated test vector`() {
        fun SHAKEDigest.read(size: Int) = ByteArray(size).also { doOutput(it, 0, size) }
        fun SHAKEDigest.write(bytes: ByteArray) = update(bytes, 0, bytes.size)
        val input = SHAKEDigest(128)
        val output = SHAKEDigest(128)
        repeat(100) {
            val seed = input.read(64)
            val publicKey = KeyEncapsulation.publicKeyOf(seed)
            output.write(publicKey)
            val sent = MLKEMGenerator(SecureRandom()).internalGenerateEncapsulated(
                MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, publicKey), input.read(32)
            )
            output.write(sent.encapsulation)
            output.write(sent.secret)
            assertArrayEquals(sent.secret, KeyEncapsulation.decapsulate(seed, sent.encapsulation))
            output.write(KeyEncapsulation.decapsulate(seed, input.read(1088)))
        }
        assertEquals(
            "1114b1b6699ed191734fa339376afa7e285c9e6acf6ff0177d346696ce564415",
            output.read(32).joinToString("") { "%02x".format(it) }
        )
    }
}
