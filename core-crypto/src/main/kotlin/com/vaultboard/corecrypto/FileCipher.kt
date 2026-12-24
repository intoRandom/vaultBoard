// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/FileCipher.kt

package com.vaultboard.corecrypto

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher

class FileTooLargeException : Exception()

/**
 * Cifrado de archivos por bloques con AES-256-GCM (definitions.md §14), sin cargarlos enteros en
 * memoria. El nonce de cada bloque lleva su posición y si es el último: quitar, mover o repetir
 * bloques, o cortar el archivo, hace fallar el descifrado.
 *
 * Los nonces se repiten entre archivos, así que cada clave cifra UN solo archivo: siempre de [newKey].
 */
object FileCipher {

    const val KEY_SIZE_BYTES = AeadCipher.KEY_SIZE_BYTES
    const val CHUNK_SIZE_BYTES = 64 * 1024
    const val TAG_SIZE_BYTES = AeadCipher.TAG_SIZE_BYTES

    fun newKey(): ByteArray = secureRandomBytes(KEY_SIZE_BYTES)

    /**
     * Cifra [input] hasta su final y devuelve cuántos bytes leyó. Lanza [FileTooLargeException] si
     * supera [maxBytes]. [onChunk] se llama antes de cada bloque y puede lanzar para cancelar.
     * No cierra los flujos.
     */
    fun encrypt(key: ByteArray, input: InputStream, output: OutputStream, maxBytes: Long, onChunk: () -> Unit = {}): Long =
        process(Cipher.ENCRYPT_MODE, key, input, output, CHUNK_SIZE_BYTES, maxBytes, onChunk)

    /**
     * Descifra lo que produjo [encrypt] y devuelve cuántos bytes leyó. Lanza AEADBadTagException si
     * algo fue alterado; lo ya escrito en [output] debe descartarse entonces.
     */
    fun decrypt(key: ByteArray, input: InputStream, output: OutputStream, onChunk: () -> Unit = {}): Long =
        process(Cipher.DECRYPT_MODE, key, input, output, CHUNK_SIZE_BYTES + TAG_SIZE_BYTES, Long.MAX_VALUE, onChunk)

    /** Tamaño del original a partir del cuerpo cifrado. */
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
                // Solo se sabe que un bloque es el último al no encontrar otro detrás.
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

    /** Llena [buffer] salvo que se acabe el flujo: read() puede devolver menos de lo pedido. */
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
