// core-storage/src/main/kotlin/com/vaultboard/corestorage/SqlCipherRawKey.kt

package com.vaultboard.corestorage

/**
 * Formato de key raw de SQLCipher: x'<64 hex>' en ASCII. Con él, SQLCipher usa los 32 bytes tal cual
 * en vez de tratarlos como passphrase y correr PBKDF2 en cada apertura. DB_KEY ya es aleatoria de
 * 256 bits, así que derivarla de nuevo no aporta nada.
 */
internal object SqlCipherRawKey {

    private const val HEX = "0123456789abcdef"

    /** El caller debe zeroizar el array devuelto al cerrar la DB. */
    fun encode(dbKey: ByteArray): ByteArray {
        require(dbKey.size == DbKeyProvider.DB_KEY_SIZE_BYTES) { "DB_KEY debe tener 32 bytes" }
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
