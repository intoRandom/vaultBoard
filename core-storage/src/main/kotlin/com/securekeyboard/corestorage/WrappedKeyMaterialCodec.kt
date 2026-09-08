// core-storage/src/main/kotlin/com/securekeyboard/corestorage/WrappedKeyMaterialCodec.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.WrappedKeyMaterial

/**
 * Shared binary encode/decode for WrappedKeyMaterial, used by every passphrase-envelope layer
 * (DbEnvelope, IdentityEnvelope) before AEAD-encrypting it as the envelope's plaintext.
 */
internal object WrappedKeyMaterialCodec {

    fun encode(inner: WrappedKeyMaterial): ByteArray {
        val ivLen = inner.iv.size
        return ByteArray(4 + ivLen + inner.ciphertext.size).apply {
            writeInt(this, 0, ivLen)
            inner.iv.copyInto(this, 4)
            inner.ciphertext.copyInto(this, 4 + ivLen)
        }
    }

    fun decode(bytes: ByteArray): WrappedKeyMaterial {
        val ivLen = readInt(bytes, 0)
        val iv = bytes.copyOfRange(4, 4 + ivLen)
        val ciphertext = bytes.copyOfRange(4 + ivLen, bytes.size)
        return WrappedKeyMaterial(ciphertext = ciphertext, iv = iv)
    }

    private fun writeInt(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value shr 24).toByte()
        buffer[offset + 1] = (value shr 16).toByte()
        buffer[offset + 2] = (value shr 8).toByte()
        buffer[offset + 3] = value.toByte()
    }

    private fun readInt(buffer: ByteArray, offset: Int): Int {
        return (buffer[offset].toInt() and 0xFF shl 24) or
                (buffer[offset + 1].toInt() and 0xFF shl 16) or
                (buffer[offset + 2].toInt() and 0xFF shl 8) or
                (buffer[offset + 3].toInt() and 0xFF)
    }
}
