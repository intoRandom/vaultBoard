// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/Hkdf.kt

package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters

/**
 * HKDF (RFC 5869) over SHA-256. Used to derive domain-separated key material
 * from raw ECDH output (or any other shared secret), never to encrypt data
 * directly.
 */
object Hkdf {
    fun derive(
        inputKeyMaterial: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        outputLengthBytes: Int
    ): ByteArray {
        require(outputLengthBytes > 0)

        val generator = HKDFBytesGenerator(SHA256Digest())
        generator.init(HKDFParameters(inputKeyMaterial, salt, info))

        val output = ByteArray(outputLengthBytes)
        generator.generateBytes(output, 0, outputLengthBytes)
        return output
    }
}