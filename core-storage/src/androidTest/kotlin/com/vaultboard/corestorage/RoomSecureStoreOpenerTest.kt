package com.vaultboard.corestorage

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.InvitationPeriod
import com.vaultboard.coredomain.model.PendingInvitation
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SkippedKey
import com.vaultboard.coredomain.model.StoredFile
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.coredomain.model.VaultSender
import com.vaultboard.coredomain.model.VaultText
import com.vaultboard.coredomain.model.renew
import com.vaultboard.coredomain.model.saveReceived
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

    // Context of the test APK (com.vaultboard.corestorage.test): never touches the app's data.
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

        assertTrue("A wrong key must not return data", result.isFailure)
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
            val saved = session.ratchetStates.getByContactId(id)!!.sending
            session.ratchetStates.save(saved.copy(skippedKeys = saved.skippedKeys.filter { it.position != 4L }))
            id
        }
        opener.open(dbKey).use { session ->
            val loaded = session.ratchetStates.getAll().values.single().all.single()
            assertEquals(listOf(3L, 8L), loaded.skippedKeys.map { it.position })
            assertEquals(4, loaded.tagKeyReceive[0].toInt())

            session.contacts.deleteById(id)
            assertTrue(session.ratchetStates.getAll().isEmpty())
            session.contacts.insert(Contact(id, "Same id", ByteArray(32), "x"))
            session.ratchetStates.save(state(id, emptyList()))
            assertTrue(session.ratchetStates.getByContactId(id)!!.sending.skippedKeys.isEmpty())
        }
    }

    @Test
    fun renewing_keepsThePreviousSession_untilTheNewOneReceives() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val id = session.contacts.insert(contact)
            with(session.ratchetStates) {
                save(state(id, listOf(3)))
                renew(state(id, listOf(4)))
                val (previous, new) = getByContactId(id)!!.all
                assertEquals(listOf(3L, 4L), listOf(previous, new).map { it.skippedKeys.single().position })
                saveReceived(previous)
                assertEquals(2, getByContactId(id)!!.all.size)
                saveReceived(new)
                assertEquals(new.id, getByContactId(id)!!.all.single().id)
                assertEquals(4L, getAll().getValue(id).sending.skippedKeys.single().position)
            }
        }
    }

    @Test
    fun atomically_rollsBackEverythingOnFailure() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val result = runCatching { session.atomically<Unit> { contacts.insert(contact); error("failure") } }
            assertTrue(result.isFailure)
            assertTrue(session.contacts.getAll().isEmpty())
            session.atomically { contacts.insert(contact) }
            assertEquals(1, session.contacts.getAll().size)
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
            val answered = session.ratchetStates.getByContactId(id)!!
            assertEquals(2, answered.responseTo(byteArrayOf(1))!!.single().toInt())
        }
    }

    @Test
    fun verified_persists_andChangesOnlyThatContact() = runBlocking<Unit> {
        val id = opener.open(dbKey).use { session ->
            session.contacts.insert(Contact(name = "Other", publicKey = ByteArray(32), fingerprint = "x"))
            session.contacts.insert(contact).also { session.contacts.setVerified(it, true) }
        }
        opener.open(dbKey).use { session ->
            assertEquals(listOf(id), session.contacts.getAll().filter { it.verified }.map { it.id })
            assertEquals(listOf(id), session.contacts.getAllSummaries().filter { it.verified }.map { it.id })
            session.contacts.setVerified(id, false)
            assertFalse(session.contacts.getById(id)!!.verified)
        }
    }

    @Test
    fun vaultTexts_surviveTheirContact_withItsLastName() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val id = session.contacts.insert(contact)
            val saved = session.contacts.getById(id)!!
            val first = session.vault.saveText(saved, "x".repeat(200), savedAt = 10)
            val second = session.vault.saveText(saved, "second", savedAt = 20)

            assertEquals(listOf(second, first), session.vault.getAllSummaries().map { it.id })
            assertEquals(80, session.vault.getAllSummaries().last().title.length)

            session.contacts.rename(id, "New name")
            assertEquals(VaultSender(id, "New name", verified = false), session.vault.getById(first)!!.sender)

            session.contacts.setVerified(id, true)
            val verified = VaultSender(id, "New name", verified = true)
            assertEquals(verified, session.vault.getById(first)!!.sender)
            assertEquals(setOf(verified), session.vault.getAllSummaries().map { it.sender }.toSet())

            session.contacts.deleteById(id)
            val deleted = VaultSender(null, "New name", verified = false)
            assertEquals(deleted, session.vault.getById(first)!!.sender)
            assertEquals(setOf(deleted), session.vault.getAllSummaries().map { it.sender }.toSet())
            assertEquals(200, (session.vault.getById(first) as VaultText).text.length)

            session.vault.deleteById(first)
            assertEquals(listOf(second), session.vault.getAllSummaries().map { it.id })
        }
    }

    @Test
    fun vaultFiles_areFoundByTheirMessage_untilDeleted() = runBlocking<Unit> {
        opener.open(dbKey).use { session ->
            val saved = session.contacts.getById(session.contacts.insert(contact))!!
            val file = StoredFile("photo.jpg", "image/jpeg", 1234, "stored-1", byteArrayOf(5))
            val id = session.vault.saveFile(saved, file, sourceTag = byteArrayOf(1, 2), savedAt = 10)

            val summary = session.vault.getAllSummaries().single()
            assertEquals("photo.jpg", summary.title)
            assertEquals(1234L, summary.fileSize)
            val loaded = (session.vault.getById(id) as VaultFile).file
            assertEquals("image/jpeg", loaded.mimeType)
            assertEquals(5, loaded.key.single().toInt())
            assertEquals(setOf("stored-1"), session.vault.getStoredNames())
            assertEquals(id, session.vault.findFile(byteArrayOf(1, 2)))
            assertEquals(null, session.vault.findFile(byteArrayOf(1, 3)))

            session.vault.deleteById(id)
            assertEquals(null, session.vault.findFile(byteArrayOf(1, 2)))
        }
    }

    private fun <T> withDatabase(block: (SupportSQLiteDatabase) -> T): T {
        val database = SecureDatabase.open(context, SqlCipherRawKey.encode(dbKey))
        try {
            return block(database.openHelper.writableDatabase)
        } finally {
            database.close()
        }
    }

    private fun SupportSQLiteDatabase.pragma(name: String): Int =
        query("PRAGMA $name").use { it.moveToFirst(); it.getInt(0) }

    private suspend fun saveAndDeleteLongText() = opener.open(dbKey).use { session ->
        val sender = session.contacts.getAll().single()
        session.vault.deleteById(session.vault.saveText(sender, "x".repeat(100_000), savedAt = 1))
    }

    @Test
    fun deletedData_isOverwritten() = withDatabase { assertEquals(1, it.pragma("secure_delete")) }

    @Test
    fun freeSpace_isCleanedOnce_keepingTheData() = runBlocking<Unit> {
        opener.open(dbKey).use { it.contacts.insert(contact) }
        saveAndDeleteLongText()
        // Already clean: it is not repeated, and the free space is still there.
        withDatabase {
            assertEquals(CLEANED_ID, it.pragma("application_id"))
            assertTrue(it.pragma("freelist_count") > 0)
            it.execSQL("PRAGMA application_id = 0") // like a DB from before this change
        }
        withDatabase {
            assertEquals(0, it.pragma("freelist_count"))
            assertEquals(CLEANED_ID, it.pragma("application_id"))
        }
        assertEquals("Test contact", opener.open(dbKey).use { it.contacts.getAll().single().name })
    }

    private fun invitation(code: Byte, expiresAt: Long, kem: ByteArray? = null) = PendingInvitation(
        code = byteArrayOf(code), ratchetMode = if (kem == null) RatchetMode.SYMMETRIC else RatchetMode.POST_QUANTUM,
        period = InvitationPeriod(createdAt = code.toLong(), expiresAt = expiresAt), payload = byteArrayOf(code, 1),
        ephemeralPrivateKey = byteArrayOf(code, 2), kemPrivateKey = kem
    )

    @Test
    fun invitations_areFoundByCode_andDeletedWhenUsedOrExpired() = runBlocking<Unit> {
        val used = opener.open(dbKey).use { session ->
            session.invitations.insert(invitation(1, expiresAt = 100))
            session.invitations.insert(invitation(2, expiresAt = 200, kem = byteArrayOf(9)))
        }
        opener.open(dbKey).use { session ->
            val stored = session.invitations.getByCode(byteArrayOf(2))!!
            assertEquals(used, stored.id)
            assertEquals(RatchetMode.POST_QUANTUM, stored.ratchetMode)
            assertEquals(InvitationPeriod(2, 200), stored.period)
            assertEquals(listOf(1, 2, 9), listOf(stored.payload, stored.ephemeralPrivateKey, stored.kemPrivateKey!!).map { it.last().toInt() })
            assertEquals(listOf(2L, 1L), session.invitations.getAllSummaries().map { it.period.createdAt })

            session.invitations.deleteExpired(now = 100)
            assertEquals(listOf(used), session.invitations.getAllSummaries().map { it.id })
            session.invitations.deleteById(used)
            assertEquals(null, session.invitations.getByCode(byteArrayOf(2)))
        }
    }
}
