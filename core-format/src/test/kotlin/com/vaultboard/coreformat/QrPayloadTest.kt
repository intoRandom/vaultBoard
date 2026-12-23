// core-format/src/test/kotlin/com/vaultboard/coreformat/QrPayloadTest.kt

package com.vaultboard.coreformat

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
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
    }

    @Test
    fun `unrelated or truncated codes are rejected`() {
        assertThrows<QrDecodeException> { QrPayload.decode("https://example.com/some/long/path/here".toByteArray()) }
        val init = QrPayload.encode(QrPayload.Init(key, Random.nextBytes(16)))
        assertThrows<QrDecodeException> { QrPayload.decode(init.copyOf(init.size - 1)) }
    }
}
