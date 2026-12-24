// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SecureRandomBytes.kt

package com.vaultboard.corecrypto

import java.security.SecureRandom

/** Único origen de claves, nonces y salts aleatorios. */
fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }
