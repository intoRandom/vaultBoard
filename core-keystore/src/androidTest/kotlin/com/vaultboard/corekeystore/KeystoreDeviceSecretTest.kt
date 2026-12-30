package com.vaultboard.corekeystore

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreDeviceSecretTest {

    private val aliases = listOf("test_passphrase_key", "test_passphrase_key_other")
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val input = ByteArray(32) { it.toByte() }

    @Before
    @After
    fun deleteKeys() = aliases.filter(keyStore::containsAlias).forEach(keyStore::deleteEntry)

    @Test
    fun sameKey_givesTheSameResult_alsoFromAnotherInstance() {
        val first = KeystoreDeviceSecret(aliases[0]).bind(input, createIfMissing = true)
        assertEquals(32, first.size)
        assertFalse(input.contentEquals(first))
        assertArrayEquals(first, KeystoreDeviceSecret(aliases[0]).bind(input, createIfMissing = true))
        assertArrayEquals(first, KeystoreDeviceSecret(aliases[0]).bind(input, createIfMissing = false))
    }

    /** Dos claves hacen de dos teléfonos. */
    @Test
    fun anotherPhone_givesAnotherResult() {
        val (a, b) = aliases.map { KeystoreDeviceSecret(it).bind(input, createIfMissing = true) }
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun missingKey_isNotCreatedWhenOpening() {
        assertThrows(IllegalStateException::class.java) {
            KeystoreDeviceSecret(aliases[0]).bind(input, createIfMissing = false)
        }
        assertFalse(keyStore.containsAlias(aliases[0]))
    }

    @Test
    fun keyMaterial_cannotBeExtracted() {
        KeystoreDeviceSecret(aliases[0]).bind(input, createIfMissing = true)
        assertNull(keyStore.getKey(aliases[0], null).encoded)
    }
}
