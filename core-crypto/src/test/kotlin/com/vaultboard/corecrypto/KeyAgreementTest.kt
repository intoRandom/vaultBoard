package com.vaultboard.corecrypto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KeyAgreementTest {

    /** RFC 7748, section 6.1. */
    @Test
    fun `matches the official X25519 vector`() {
        fun String.bytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val secret = KeyAgreement.deriveSharedSecret(
            "5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb".bytes(),
            "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a".bytes()
        )
        assertEquals(
            "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742",
            secret.joinToString("") { "%02x".format(it) }
        )
    }
}
