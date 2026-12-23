package com.vaultboard.corestorage

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.SkippedKey
import java.security.SecureRandom
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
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

    private fun state(contactId: Long, skipped: List<Long>) = RatchetState(
        contactId, ByteArray(32) { 1 }, ByteArray(32) { 2 }, ByteArray(32) { 3 }, ByteArray(32) { 4 },
        counterSend = 5, counterReceive = 9,
        skippedKeys = skipped.map { SkippedKey(it, ByteArray(32) { 7 }) }
    )

    @Test
    fun skippedKeys_areReplacedOnSave_andRemovedWithContact() = runBlocking<Unit> {
        val id = opener.open(dbKey).use { session ->
            val id = session.contacts.insert(contact)
            session.ratchetStates.save(state(id, listOf(3, 4, 8)))
            session.ratchetStates.save(state(id, listOf(3, 8)))
            id
        }
        opener.open(dbKey).use { session ->
            val loaded = session.ratchetStates.getAll().single()
            assertEquals(listOf(3L, 8L), loaded.skippedKeys.map { it.position })
            assertEquals(4, loaded.tagKeyReceive[0].toInt())

            session.contacts.deleteById(id)
            assertTrue(session.ratchetStates.getAll().isEmpty())
            session.contacts.insert(Contact(id, "Same id", ByteArray(32), "x"))
            session.ratchetStates.save(state(id, emptyList()))
            assertTrue(session.ratchetStates.getByContactId(id)!!.skippedKeys.isEmpty())
        }
    }

    @Test
    fun atomically_rollsBackEverythingOnFailure() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val result = runCatching { session.atomically<Unit> { contacts.insert(contact); error("fallo") } }
            assertTrue(result.isFailure)
            assertTrue(session.contacts.getAll().isEmpty())
            session.atomically { contacts.insert(contact) }
            assertEquals(1, session.contacts.getAll().size)
        }
    }

    /** Crea la DB tal como la dejaba la versión 1 (schemas/…/1.json) y la abre con la actual. */
    @Test
    fun migration1to2_keepsIdentityAndLevel_andRemovesContacts() = runBlocking<Unit> {
        createOldDatabase(
            version = 1,
            identityHash = "e1ef590782b3ef1a5c06459f8056fa75",
            "CREATE TABLE IF NOT EXISTS `contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `publicKey` BLOB NOT NULL, `fingerprint` TEXT NOT NULL, `ratchetMode` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `ratchet_states` (`contactId` INTEGER NOT NULL, `chainKeySend` BLOB NOT NULL, `chainKeyReceive` BLOB NOT NULL, `counterSend` INTEGER NOT NULL, `counterReceive` INTEGER NOT NULL, PRIMARY KEY(`contactId`), FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `identity` (`id` INTEGER NOT NULL, `publicKey` BLOB NOT NULL, `innerCiphertext` BLOB NOT NULL, `innerIv` BLOB NOT NULL, `envelopeCiphertext` BLOB NOT NULL, `envelopeIv` BLOB NOT NULL, `envelopeSalt` BLOB NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `securityLevel` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "INSERT INTO contacts VALUES (1, 'Old contact', x'01', 'f', 0)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', 3, 4)",
            "INSERT INTO identity VALUES (0, x'0A', x'0B', x'0C', x'0D', x'0E', x'0F')",
            "INSERT INTO app_settings VALUES (0, ${SecurityLevel.HIGH.ordinal})"
        )

        opener.open(dbKey).use { session ->
            assertEquals(0x0A, session.identity.get()!!.publicKey.single().toInt())
            assertEquals(SecurityLevel.HIGH, session.settings.getSecurityLevel())
            assertTrue(session.contacts.getAll().isEmpty())
            assertTrue(session.ratchetStates.getAll().isEmpty())
            val id = session.contacts.insert(contact)
            session.ratchetStates.save(state(id, listOf(1)))
        }
    }

    /** Igual con la versión 2 (schemas/…/2.json): aquí no se pierde nada. */
    @Test
    fun migration2to3_keepsContactsAndSessions() = runBlocking<Unit> {
        createOldDatabase(
            2,
            "6e71b4c229ca8a976a1fa0066d7fe514",
                "CREATE TABLE IF NOT EXISTS `contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `publicKey` BLOB NOT NULL, `fingerprint` TEXT NOT NULL, `ratchetMode` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `ratchet_states` (`contactId` INTEGER NOT NULL, `chainKeySend` BLOB NOT NULL, `chainKeyReceive` BLOB NOT NULL, `tagKeySend` BLOB NOT NULL, `tagKeyReceive` BLOB NOT NULL, `counterSend` INTEGER NOT NULL, `counterReceive` INTEGER NOT NULL, PRIMARY KEY(`contactId`), FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "CREATE TABLE IF NOT EXISTS `skipped_keys` (`contactId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `messageKey` BLOB NOT NULL, PRIMARY KEY(`contactId`, `position`), FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "CREATE TABLE IF NOT EXISTS `identity` (`id` INTEGER NOT NULL, `publicKey` BLOB NOT NULL, `innerCiphertext` BLOB NOT NULL, `innerIv` BLOB NOT NULL, `envelopeCiphertext` BLOB NOT NULL, `envelopeIv` BLOB NOT NULL, `envelopeSalt` BLOB NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `securityLevel` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 0)",
                "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9)",
                "INSERT INTO skipped_keys VALUES (1, 7, x'07')"
        )
        opener.open(dbKey).use { session ->
            assertEquals("Ana", session.contacts.getAll().single().name)
            val state = session.ratchetStates.getByContactId(1)!!
            assertEquals(5L, state.counterSend)
            assertEquals(7L, state.skippedKeys.single().position)
            assertEquals(null, state.answered)
        }
    }

    @Test
    fun answeredInvitation_persists() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val id = session.contacts.insert(contact)
            val keys = ByteArray(32)
            session.ratchetStates.save(
                RatchetState(id, keys, keys, keys, keys, answered = AnsweredInvitation(byteArrayOf(1), byteArrayOf(2)))
            )
            val answered = session.ratchetStates.getByContactId(id)!!.answered!!
            assertEquals(2, answered.responseNonceFor(byteArrayOf(1))!!.single().toInt())
        }
    }

    private fun createOldDatabase(version: Int, identityHash: String, vararg statements: String) {
        System.loadLibrary("sqlcipher")
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                statements.forEach(db::execSQL)
                db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$identityHash')")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        SupportOpenHelperFactory(SqlCipherRawKey.encode(dbKey)).create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name("vaultboard.db").callback(callback).build()
        ).use { it.writableDatabase }
    }
}
