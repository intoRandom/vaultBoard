// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/IdentityGenerator.kt
package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.security.SecureRandom

/**
 * Generates a fresh X25519 identity key pair.
 *
 * This is a pure function: it has no notion of "the app's identity", storage,
 * or persistence. It can be called again later to support key rotation
 * (pending checkpoint) without any change to this function itself — callers
 * decide what to do with the result (store as active identity, mark previous
 * one as revoked, etc.).
 */
object IdentityGenerator {

    fun generateIdentity(random: SecureRandom = SecureRandom()): X25519KeyPair {
        val generator = X25519KeyPairGenerator()
        generator.init(X25519KeyGenerationParameters(random))

        val keyPair = generator.generateKeyPair()
        val privateParams = keyPair.private as X25519PrivateKeyParameters
        val publicParams = keyPair.public as X25519PublicKeyParameters

        return X25519KeyPair(
            privateKey = privateParams.encoded,
            publicKey = publicParams.encoded
        )
    }
}