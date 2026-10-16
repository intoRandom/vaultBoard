// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/IdentityGeneratorTest.kt

package com.securekeyboard.corecrypto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class IdentityGeneratorTest {

    @Test
    fun `generated keys have correct X25519 size`() {
        val identity = IdentityGenerator.generateIdentity()

        assertEquals(X25519KeyPair.X25519_KEY_SIZE_BYTES, identity.privateKey.size)
        assertEquals(X25519KeyPair.X25519_KEY_SIZE_BYTES, identity.publicKey.size)
    }

    @Test
    fun `private and public keys are not identical`() {
        val identity = IdentityGenerator.generateIdentity()

        assertFalse(identity.privateKey.contentEquals(identity.publicKey))
    }

    @Test
    fun `two generated identities are different (randomness sanity check)`() {
        val first = IdentityGenerator.generateIdentity()
        val second = IdentityGenerator.generateIdentity()

        assertNotEquals(first, second)
        assertFalse(first.privateKey.contentEquals(second.privateKey))
        assertFalse(first.publicKey.contentEquals(second.publicKey))
    }

    @Test
    fun `key pair equality is content-based`() {
        val identity = IdentityGenerator.generateIdentity()
        val copy = X25519KeyPair(identity.privateKey.copyOf(), identity.publicKey.copyOf())

        assertEquals(identity, copy)
    }
}