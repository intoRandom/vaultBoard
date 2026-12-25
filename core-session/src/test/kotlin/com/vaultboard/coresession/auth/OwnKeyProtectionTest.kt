package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** La capa de passphrase de las claves propias. La de Keystore solo existe en un dispositivo. */
class OwnKeyProtectionTest {

    private val ownKeys = OwnKeyProtection()
    private val envelopeCipher = PassphraseEnvelopeCipher()
    private val keystoreLayer = WrappedKeyMaterial(ByteArray(48) { it.toByte() }, ByteArray(12) { 7 })

    private suspend fun stored(passphrase: String): StoredIdentity =
        envelopeCipher.wrap(keystoreLayer, passphrase).let { StoredIdentity(byteArrayOf(1), it.ciphertext, it.iv, it.salt) }

    private suspend fun StoredIdentity.open(passphrase: String): WrappedKeyMaterial =
        envelopeCipher.unwrap(PassphraseEnvelope(envelopeCiphertext, envelopeIv, envelopeSalt), passphrase)

    @Test
    fun rewrap_keepsTheKey_andOnlyTheNewPassphraseOpensIt() = runBlocking<Unit> {
        val changed = ownKeys.rewrap(stored("old"), currentPassphrase = "old", newPassphrase = "new")
        assertEquals(1, changed.publicKey.single().toInt())
        assertEquals(keystoreLayer, changed.open("new"))
        assertThrows(AEADBadTagException::class.java) { runBlocking { ownKeys.checkPassphrase(changed, "old") } }
    }

    /** Low usa la passphrase vacía: subir y bajar de nivel no debe perder la clave. */
    @Test
    fun rewrap_worksFromAndToLow() = runBlocking<Unit> {
        val medium = ownKeys.rewrap(stored(""), currentPassphrase = "", newPassphrase = "new")
        assertThrows(AEADBadTagException::class.java) { runBlocking { ownKeys.checkPassphrase(medium, "") } }
        val low = ownKeys.rewrap(medium, currentPassphrase = "new", newPassphrase = "")
        assertEquals(keystoreLayer, low.open(""))
    }

    /** Antes funcionaba con cualquiera: una copia de la clave se guardaba sin la capa de passphrase. */
    @Test
    fun rewrap_needsTheCurrentPassphrase() = runBlocking<Unit> {
        val stored = stored("old")
        assertThrows(AEADBadTagException::class.java) {
            runBlocking { ownKeys.rewrap(stored, currentPassphrase = "wrong", newPassphrase = "new") }
        }
    }
}
