// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/FileCipher.kt

package com.vaultboard.corecrypto

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher

class FileTooLargeException : Exception()

/**
 * Chunked file encryption with AES-256-GCM (definitions.md §14), without loading whole files into
 * memory. Each chunk's nonce carries its position and whether it is the last one: removing, moving or
 * repeating chunks, or truncating the file, makes decryption fail.
 *
 * Nonces repeat across files, so each key encrypts ONE single file: always from [newKey].
 */
object FileCipher {

    const val KEY_SIZE_BYTES = AeadCipher.KEY_SIZE_BYTES
    const val CHUNK_SIZE_BYTES = 64 * 1024
    const val TAG_SIZE_BYTES = AeadCipher.TAG_SIZE_BYTES

    fun newKey(): ByteArray = secureRandomBytes(KEY_SIZE_BYTES)

    /**
     * Encrypts [input] to its end and returns how many bytes it read. Throws [FileTooLargeException] if it
     * exceeds [maxBytes]. [onChunk] is called before each chunk and may throw to cancel.
     * Does not close the streams.
     */
    fun encrypt(key: ByteArray, input: InputStream, output: OutputStream, maxBytes: Long, onChunk: () -> Unit = {}): Long =
        process(Cipher.ENCRYPT_MODE, key, input, output, CHUNK_SIZE_BYTES, maxBytes, onChunk)

    /**
     * Decrypts what [encrypt] produced and returns how many bytes it read. Throws AEADBadTagException if
     * something was altered; whatever was already written to [output] must then be discarded.
     */
    fun decrypt(key: ByteArray, input: InputStream, output: OutputStream, onChunk: () -> Unit = {}): Long =
        process(Cipher.DECRYPT_MODE, key, input, output, CHUNK_SIZE_BYTES + TAG_SIZE_BYTES, Long.MAX_VALUE, onChunk)

    /** Size of the original, from the encrypted body. */
    fun plainSize(encryptedSize: Long): Long {
        val sealedChunk = CHUNK_SIZE_BYTES + TAG_SIZE_BYTES
        val chunks = (encryptedSize + sealedChunk - 1) / sealedChunk
        return encryptedSize - chunks * TAG_SIZE_BYTES
    }

    private fun process(
        mode: Int, key: ByteArray, input: InputStream, output: OutputStream, chunkSize: Int, maxBytes: Long, onChunk: () -> Unit
    ): Long {
        val session = AeadCipher.Session(mode, key)
        var current = ByteArray(chunkSize)
        var next = ByteArray(chunkSize)
        val result = ByteArray(chunkSize + TAG_SIZE_BYTES)
        try {
            var size = input.readChunk(current)
            var total = size.toLong()
            var index = 0L
            while (true) {
                onChunk()
                if (total > maxBytes) throw FileTooLargeException()
                // A chunk is only known to be the last one when no other is found after it.
                val nextSize = if (size == chunkSize) input.readChunk(next) else 0
                val last = nextSize == 0
                output.write(result, 0, session.process(nonce(index, last), current, size, result))
                if (last) return total

                val previous = current
                current = next
                next = previous
                size = nextSize
                total += nextSize
                index++
            }
        } finally {
            current.fill(0)
            next.fill(0)
            result.fill(0)
        }
    }

    private fun nonce(index: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(AeadCipher.NONCE_SIZE_BYTES).putLong(index).put(if (last) 1 else 0).array()

    /** Fills [buffer] unless the stream ends: read() may return less than requested. */
    private fun InputStream.readChunk(buffer: ByteArray): Int {
        var filled = 0
        while (filled < buffer.size) {
            val read = read(buffer, filled, buffer.size - filled)
            if (read < 0) break
            filled += read
        }
        return filled
    }
}
