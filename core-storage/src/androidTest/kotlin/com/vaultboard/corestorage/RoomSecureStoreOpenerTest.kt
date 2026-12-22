package com.vaultboard.corestorage

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultboard.coredomain.model.Contact
import java.security.SecureRandom
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSecureStoreOpenerTest {

    // Contexto del APK de test (com.vaultboard.corestorage.test): nunca toca los datos de la app.
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val opener = RoomSecureStoreOpener(context)
    private val dbKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val contact = Contact(name = "Test contact", publicKey = ByteArray(32) { 1 }, fingerprint = "abc")

    @Before
    @After
    fun deleteDb() {
        context.deleteDatabase("vaultboard.db")
    }

    @Test
    fun dataPersistsAcrossReopen_andFileIsEncrypted() = runBlocking<Unit> {
        val id = opener.open(dbKey).use { it.contacts.insert(contact) }

        val reopenMs = measureTimeMillis {
            assertEquals("Test contact", opener.open(dbKey).use { it.contacts.getById(id) }?.name)
        }
        Log.i("RoomSecureStoreOpenerTest", "reopen=${reopenMs}ms")

        val header = context.getDatabasePath("vaultboard.db").readBytes().copyOf(15)
        assertFalse(String(header, Charsets.US_ASCII).startsWith("SQLite format"))
    }

    @Test
    fun wrongKey_cannotReadData() = runBlocking<Unit> {
        opener.open(dbKey).use { it.contacts.insert(contact) }
        val wrongKey = dbKey.copyOf().also { it[0] = (it[0] + 1).toByte() }

        val result = runCatching { opener.open(wrongKey).use { it.contacts.getAll() } }

        assertTrue("Una key incorrecta no debe devolver datos", result.isFailure)
    }
}
