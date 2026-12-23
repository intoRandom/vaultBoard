// core-format/src/test/kotlin/com/vaultboard/coreformat/QrPayloadTest.kt

package com.vaultboard.coreformat

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class QrPayloadTest {

    private val key = Random.nextBytes(32)

    @Test
    fun `init round trips`() {
        val init = QrPayload.Init(key, Random.nextBytes(16))
        val decoded = QrPayload.decode(QrPayload.encode(init)) as QrPayload.Init
        assertArrayEquals(key, decoded.publicKey)
        assertArrayEquals(init.nonce, decoded.nonce)
    }

    @Test
    fun `response round trips and carries the session salt`() {
        val response = QrPayload.Response(key, Random.nextBytes(8), Random.nextBytes(16), Random.nextBytes(16))
        val decoded = QrPayload.decode(QrPayload.encode(response)) as QrPayload.Response
        assertArrayEquals(response.recipient, decoded.recipient)
        assertArrayEquals(response.initNonce + response.responseNonce, decoded.sessionSalt)
    }

    @Test
    fun `codes from the previous version are reported as such`() {
        val v1 = byteArrayOf(0, 1) + key + byteArrayOf(0)
        assertThrows<QrVersionException> { QrPayload.decode(v1) }
        val v2 = byteArrayOf(0, 2) + key + byteArrayOf(0) + Random.nextBytes(16)
        assertThrows<QrVersionException> { QrPayload.decode(v2) }
    }

    @Test
    fun `post-quantum codes round trip and fit in one QR`() {
        val init = QrPayload.Init(key, Random.nextBytes(16), kemPublicKey = Random.nextBytes(1184))
        val decodedInit = QrPayload.decode(QrPayload.encode(init)) as QrPayload.Init
        assertArrayEquals(init.kemPublicKey, decodedInit.kemPublicKey)
        assertEquals(3, decodedInit.ratchetMode)

        val kem = QrPayload.KemReply(Random.nextBytes(32), Random.nextBytes(1088))
        val response = QrPayload.Response(key, Random.nextBytes(8), Random.nextBytes(16), Random.nextBytes(16), kem)
        val decoded = QrPayload.decode(QrPayload.encode(response)) as QrPayload.Response
        assertArrayEquals(kem.keyHash, decoded.kem!!.keyHash)
        assertArrayEquals(kem.ciphertext, decoded.kem!!.ciphertext)
        assertArrayEquals(response.sessionSalt, decoded.sessionSalt)

        // 1235 bytes es el tamaño probado entre teléfonos.
        assertTrue(maxOf(QrPayload.encode(init).size, QrPayload.encode(response).size) <= 1235)
    }

    @Test
    fun `the encryption type cannot be changed without breaking the code`() {
        val standard = QrPayload.encode(QrPayload.Init(key, Random.nextBytes(16)))
        assertThrows<QrDecodeException> { QrPayload.decode(standard.copyOf().also { it[2] = 3 }) }
        val postQuantum = QrPayload.encode(QrPayload.Init(key, Random.nextBytes(16), Random.nextBytes(1184)))
        assertThrows<QrDecodeException> { QrPayload.decode(postQuantum.copyOf().also { it[2] = 0 }) }
        assertThrows<QrVersionException> { QrPayload.decode(standard.copyOf().also { it[2] = 2 }) }
    }

    @Test
    fun `unrelated or truncated codes are rejected`() {
        assertThrows<QrDecodeException> { QrPayload.decode("https://example.com/some/long/path/here".toByteArray()) }
        val init = QrPayload.encode(QrPayload.Init(key, Random.nextBytes(16)))
        assertThrows<QrDecodeException> { QrPayload.decode(init.copyOf(init.size - 1)) }
    }
}
