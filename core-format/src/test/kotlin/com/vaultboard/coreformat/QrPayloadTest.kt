// core-format/src/test/kotlin/com/vaultboard/coreformat/QrPayloadTest.kt

package com.vaultboard.coreformat

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QrPayloadTest {

    private val key = Random.nextBytes(32)
    private val ephemeral = Random.nextBytes(32)

    private fun init(kem: ByteArray? = null, createdAt: Long = 1_798_000_000, validity: Long = 86_400) =
        QrPayload.Init(key, ephemeral, createdAt, validity, kem)

    private fun response(kem: ByteArray? = null) =
        QrPayload.Response(key, Random.nextBytes(16), ephemeral, kem, Random.nextBytes(16))

    @Test
    fun `init round trips`() {
        val decoded = QrPayload.decode(QrPayload.encode(init())) as QrPayload.Init
        assertArrayEquals(key, decoded.publicKey)
        assertArrayEquals(ephemeral, decoded.ephemeralKey)
        assertEquals(1_798_000_000, decoded.createdAt)
        assertEquals(86_400, decoded.validitySeconds)
        assertNull(decoded.kemPublicKey)
    }

    @Test
    fun `dates after 2038 are kept`() {
        val decoded = QrPayload.decode(QrPayload.encode(init(createdAt = 4_000_000_000))) as QrPayload.Init
        assertEquals(4_000_000_000, decoded.createdAt)
        assertThrows<IllegalArgumentException> { QrPayload.encode(init(createdAt = 5_000_000_000)) }
        assertThrows<IllegalArgumentException> { QrPayload.encode(init(validity = -1)) }
    }

    @Test
    fun `response round trips and its seal goes last`() {
        val response = response()
        val bytes = QrPayload.encode(response)
        val decoded = QrPayload.decode(bytes) as QrPayload.Response
        assertArrayEquals(response.invitationId, decoded.invitationId)
        assertArrayEquals(ephemeral, decoded.ephemeralKey)
        assertArrayEquals(response.seal, decoded.seal)
        assertArrayEquals(bytes, QrPayload.encodeUnsealed(decoded) + decoded.seal)
    }

    @Test
    fun `codes from the previous versions are reported as such`() {
        for (version in 1..3) {
            val old = byteArrayOf(0, version.toByte(), 0) + key + Random.nextBytes(16)
            assertThrows<QrVersionException> { QrPayload.decode(old) }
        }
    }

    /** 1.273 bytes es lo que cabe en 117 cuadros por lado, el tamaño probado entre teléfonos. */
    @Test
    fun `post-quantum codes round trip and sizes are the documented ones`() {
        val kemKey = Random.nextBytes(1184)
        val invitation = QrPayload.encode(init(kemKey))
        val decoded = QrPayload.decode(invitation) as QrPayload.Init
        assertArrayEquals(kemKey, decoded.kemPublicKey)
        assertEquals(3, decoded.ratchetMode)

        val ciphertext = Random.nextBytes(1088)
        val reply = QrPayload.encode(response(ciphertext))
        assertArrayEquals(ciphertext, (QrPayload.decode(reply) as QrPayload.Response).kemCiphertext)

        assertEquals(
            listOf(75, 99, 1259, 1187),
            listOf(QrPayload.encode(init()), QrPayload.encode(response()), invitation, reply).map { it.size }
        )
    }

    @Test
    fun `the encryption type cannot be changed without breaking the code`() {
        val standard = QrPayload.encode(init())
        assertThrows<QrDecodeException> { QrPayload.decode(standard.copyOf().also { it[2] = 3 }) }
        val postQuantum = QrPayload.encode(init(Random.nextBytes(1184)))
        assertThrows<QrDecodeException> { QrPayload.decode(postQuantum.copyOf().also { it[2] = 0 }) }
        assertThrows<QrVersionException> { QrPayload.decode(standard.copyOf().also { it[2] = 2 }) }
    }

    @Test
    fun `unrelated or truncated codes are rejected`() {
        assertThrows<QrDecodeException> { QrPayload.decode("https://example.com/some/long/path/here".toByteArray()) }
        val init = QrPayload.encode(init())
        assertThrows<QrDecodeException> { QrPayload.decode(init.copyOf(init.size - 1)) }
        assertThrows<QrDecodeException> { QrPayload.decode(init + 0) }
    }
}
