package com.vaultboard.corestorage

import org.junit.Assert.assertEquals
import org.junit.Test

class PassphraseKdfTest {

    /**
     * Calculado con BouncyCastle 1.78.1. Si una actualización lo cambia, nadie podría volver a entrar:
     * la passphrase correcta daría otra clave.
     */
    @Test
    fun derivedKey_neverChanges() {
        val key = PassphraseKdf.deriveKey("Correct-Horse-1ñ", ByteArray(16) { it.toByte() })
        assertEquals(
            "736b23612190b7f2129acb501605ef968f3a725cf3e22bd2ced5a29285da039c",
            key.encoded.joinToString("") { "%02x".format(it) }
        )
    }
}
