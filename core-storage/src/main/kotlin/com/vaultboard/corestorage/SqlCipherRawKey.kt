// core-storage/src/main/kotlin/com/vaultboard/corestorage/SqlCipherRawKey.kt

package com.vaultboard.corestorage

/**
 * SQLCipher's raw key format: x'<64 hex>' in ASCII. With it, SQLCipher uses the 32 bytes as they are
 * instead of treating them as a passphrase and running PBKDF2 on every open. DB_KEY is already 256 random
 * bits, so deriving it again adds nothing.
 */
internal object SqlCipherRawKey {

    private const val HEX = "0123456789abcdef"

    /** The caller must zeroize the returned array when closing the DB. */
    fun encode(dbKey: ByteArray): ByteArray {
        require(dbKey.size == DbKeyProvider.DB_KEY_SIZE_BYTES) { "DB_KEY must be 32 bytes" }
        val out = ByteArray(dbKey.size * 2 + 3)
        out[0] = 'x'.code.toByte()
        out[1] = '\''.code.toByte()
        dbKey.forEachIndexed { i, byte ->
            out[2 + i * 2] = HEX[(byte.toInt() shr 4) and 0xF].code.toByte()
            out[3 + i * 2] = HEX[byte.toInt() and 0xF].code.toByte()
        }
        out[out.lastIndex] = '\''.code.toByte()
        return out
    }
}
