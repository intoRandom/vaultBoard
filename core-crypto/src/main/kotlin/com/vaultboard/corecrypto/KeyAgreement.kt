// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/KeyAgreement.kt

package com.vaultboard.corecrypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters

/**
 * Derives the raw X25519 shared secret between a local private key and a
 * remote public key (ECDH). This is the pre-KDF secret — HKDF and ratchet
 * derivation happen downstream ([RatchetInit]), not here.
 */
object KeyAgreement {
    fun deriveSharedSecret(
        localPrivateKey: ByteArray,
        remotePublicKey: ByteArray
    ): ByteArray {
        require(localPrivateKey.size == X25519KeyPair.X25519_KEY_SIZE_BYTES)
        require(remotePublicKey.size == X25519KeyPair.X25519_KEY_SIZE_BYTES)

        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(localPrivateKey, 0))

        val sharedSecret = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(
            X25519PublicKeyParameters(remotePublicKey, 0),
            sharedSecret,
            0
        )
        return sharedSecret
    }
}