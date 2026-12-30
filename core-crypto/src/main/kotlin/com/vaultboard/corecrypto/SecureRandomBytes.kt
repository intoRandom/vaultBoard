// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SecureRandomBytes.kt

package com.vaultboard.corecrypto

import java.security.SecureRandom

/** The only source of random keys, nonces and salts. */
fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { SecureRandom().nextBytes(it) }
