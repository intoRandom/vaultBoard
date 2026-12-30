package com.vaultboard.corestorage

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultboard.coredomain.data.SecureStoreSession
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.VaultText
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.renew
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Starts from each previous version, created with its schema from `schemas/` and encrypted as in the app. A
 * failure here would leave users unable to get in after updating.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    // Context of the test APK (com.vaultboard.corestorage.test): never touches the app's data.
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dbKey = ByteArray(32) { it.toByte() }

    init {
        System.loadLibrary("sqlcipher")
    }

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation, SecureDatabase::class.java, emptyList(), SupportOpenHelperFactory(SqlCipherRawKey.encode(dbKey))
    )

    @Before
    @After
    fun deleteDb() {
        context.deleteDatabase(SecureDatabase.DB_NAME)
    }

    private fun createDatabase(version: Int, vararg inserts: String) =
        helper.createDatabase(SecureDatabase.DB_NAME, version).use { db -> inserts.forEach(db::execSQL) }

    /** Opens with the same code the app uses. */
    private fun openMigrated(block: suspend SecureStoreSession.() -> Unit) = runBlocking<Unit> {
        RoomSecureStoreOpener(context).open(dbKey).use { it.block() }
    }

    @Test
    fun everyOldVersion_reachesTheCurrentSchema_keepingIdentityAndLevel() {
        for (version in 1 until SecureDatabase.VERSION) {
            createDatabase(
                version,
                if (version < 7) "INSERT INTO identity VALUES (0, x'0A', x'0B', x'0C', x'0D', x'0E', x'0F')"
                else "INSERT INTO identity VALUES (0, x'0A', x'0D', x'0E', x'0F')",
                "INSERT INTO app_settings (id, securityLevel) VALUES (0, ${SecurityLevel.HIGH.ordinal})"
            )
            helper.runMigrationsAndValidate(SecureDatabase.DB_NAME, SecureDatabase.VERSION, true, *ALL_MIGRATIONS).close()
            openMigrated {
                val stored = identity.get()!!
                val fields = with(stored) {
                    listOf(publicKey, envelopeCiphertext, envelopeIv, envelopeSalt)
                }
                assertEquals("v$version", listOf(0x0A, 0x0D, 0x0E, 0x0F), fields.map { it.single().toInt() })
                assertEquals("v$version", SecurityLevel.HIGH, settings.getSecurityLevel())
            }
            deleteDb()
        }
    }

    @Test
    fun from1_removesContacts() {
        createDatabase(
            1,
            "INSERT INTO contacts VALUES (1, 'Old contact', x'01', 'f', 0)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', 3, 4)"
        )
        openMigrated {
            assertTrue(contacts.getAll().isEmpty())
            assertTrue(ratchetStates.getAll().isEmpty())
        }
    }

    @Test
    fun from2_keepsContactsAndSessions() {
        createDatabase(
            2,
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 0)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9)",
            "INSERT INTO skipped_keys VALUES (1, 7, x'07')"
        )
        openMigrated {
            assertEquals("Ana", contacts.getAll().single().name)
            val state = ratchetStates.getByContactId(1)!!.all.single()
            assertEquals(5L, state.counterSend)
            assertEquals(9L, state.counterReceive)
            assertEquals(7L, state.skippedKeys.single().position)
            assertNull(state.answered)
        }
    }

    @Test
    fun from3_keepsContactsAndSessions_asNotVerified() {
        createDatabase(
            3,
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 0)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9, x'0A', x'0B')"
        )
        openMigrated {
            val contact = contacts.getAll().single()
            assertEquals("Ana", contact.name)
            assertFalse(contact.verified)
            val state = ratchetStates.getByContactId(1)!!.all.single()
            assertEquals(5L, state.counterSend)
            assertNull(state.answered) // from the previous QR format
        }
    }

    @Test
    fun from4_keepsContactsVerifiedAndStandard() {
        createDatabase(
            4,
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 0, 1)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9, x'0A', x'0B')"
        )
        openMigrated {
            val contact = contacts.getAll().single()
            assertTrue(contact.verified)
            assertEquals(RatchetMode.SYMMETRIC, contact.ratchetMode)
            val state = ratchetStates.getByContactId(1)!!.all.single()
            assertEquals(5L, state.counterSend)
        }
    }

    @Test
    fun from5_keepsContactsAndSessions_withAnEmptyVault() {
        createDatabase(
            5,
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 3, 1, x'07')",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9, x'0A', x'0B', x'0C')"
        )
        openMigrated {
            val contact = contacts.getAll().single()
            assertTrue(contact.verified)
            assertEquals(RatchetMode.POST_QUANTUM, contact.ratchetMode)
            assertEquals(5L, ratchetStates.getByContactId(1)!!.all.single().counterSend)
            assertTrue(vault.getAllSummaries().isEmpty())
            val id = vault.saveText(contact, "hola", savedAt = 1)
            assertEquals("hola", (vault.getById(id) as VaultText).text)
        }
    }

    /** What could be opened without the passphrase also disappears from the free space. */
    @Test
    fun from6_removesTheCopyOutsideTheEnvelope() {
        createDatabase(
            6,
            "INSERT INTO identity VALUES (0, x'0A', zeroblob(3000), x'0C', x'0D', x'0E', x'0F')",
            "PRAGMA application_id = $CLEANED_ID"
        )
        openMigrated { assertEquals(0x0D, identity.get()!!.envelopeCiphertext.single().toInt()) }
        inspectDatabase { db ->
            assertEquals(
                listOf("id", "publicKey", "envelopeCiphertext", "envelopeIv", "envelopeSalt"), db.columns("identity")
            )
            db.assertFreeSpaceIsClean()
        }
    }

    @Test
    fun from7_keepsContactsAndSessions_andRemovesTheFixedPostQuantumKey() {
        createDatabase(
            7,
            "INSERT INTO identity VALUES (0, x'0A', x'0D', x'0E', x'0F')",
            "INSERT INTO identity VALUES (1, x'1A', zeroblob(3000), x'1E', x'1F')",
            "INSERT INTO app_settings VALUES (0, ${SecurityLevel.MEDIUM.ordinal})",
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 3, 1, x'07')",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 9, x'0A', x'0B', x'0C')",
            "INSERT INTO skipped_keys VALUES (1, 7, x'07')",
            "INSERT INTO vault_items (type, contactId, contactName, savedAt, text) VALUES (0, 1, 'Ana', 1, 'hola')",
            "PRAGMA application_id = $CLEANED_ID"
        )
        openMigrated {
            assertEquals(0x0D, identity.get()!!.envelopeCiphertext.single().toInt())
            val contact = contacts.getAll().single()
            assertTrue(contact.verified)
            assertEquals(RatchetMode.POST_QUANTUM, contact.ratchetMode)
            val state = ratchetStates.getByContactId(1)!!.all.single()
            assertEquals(5L to 9L, state.counterSend to state.counterReceive)
            assertEquals(listOf(1, 2, 3, 4), with(state) {
                listOf(chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive).map { it.single().toInt() }
            })
            assertEquals(7L, state.skippedKeys.single().position)
            assertNull(state.answered)
            assertEquals(contact.id, vault.getAllSummaries().single().sender.contactId)
            assertTrue(invitations.getAllSummaries().isEmpty())
        }
        inspectDatabase { db ->
            assertEquals(1, db.number("SELECT COUNT(*) FROM identity"))
            db.assertFreeSpaceIsClean()
        }
    }

    @Test
    fun from8_keepsLevelAndPendingInvitations_withoutTheGeneralDuration() {
        createDatabase(
            8,
            "INSERT INTO app_settings VALUES (0, ${SecurityLevel.HIGH.ordinal}, 900000)",
            "INSERT INTO invitations VALUES (4, x'01', 3, 10, 20, x'02', x'03', x'05')"
        )
        openMigrated {
            assertEquals(SecurityLevel.HIGH, settings.getSecurityLevel())
            val invitation = invitations.getByCode(byteArrayOf(1))!!
            assertEquals(4L, invitation.id)
            assertEquals(20L, invitation.period.expiresAt)
            assertEquals(5, invitation.kemPrivateKey!!.single().toInt())
        }
        inspectDatabase { db -> assertEquals(listOf("id", "securityLevel"), db.columns("app_settings")) }
    }

    @Test
    fun from9_keepsSessionsAndTheirSkippedKeys_andAllowsASecondSession() {
        createDatabase(
            9,
            "INSERT INTO contacts VALUES (1, 'Ana', x'01', 'f', 3, 1)",
            "INSERT INTO contacts VALUES (2, 'Luis', x'02', 'g', 0, 0)",
            "INSERT INTO ratchet_states VALUES (2, x'11', x'12', x'13', x'14', 6, 8, NULL, NULL)",
            "INSERT INTO ratchet_states VALUES (1, x'01', x'02', x'03', x'04', 5, 0, x'0A', x'0B')",
            "INSERT INTO skipped_keys VALUES (2, 7, x'07')",
            "PRAGMA application_id = $CLEANED_ID"
        )
        openMigrated {
            val ana = ratchetStates.getByContactId(1)!!.all.single()
            assertEquals(listOf(1, 2, 3, 4), with(ana) {
                listOf(chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive).map { it.single().toInt() }
            })
            assertEquals(5L, ana.counterSend)
            assertEquals(0x0B, ana.answered!!.response.single().toInt())
            assertTrue(ana.skippedKeys.isEmpty())
            val luis = ratchetStates.getByContactId(2)!!.all.single()
            assertEquals(8L, luis.counterReceive)
            assertEquals(7L, luis.skippedKeys.single().position)

            ratchetStates.renew(RatchetState(2, luis.chainKeySend, luis.chainKeyReceive, luis.tagKeySend, luis.tagKeyReceive))
            assertEquals(listOf(8L, 0L), ratchetStates.getByContactId(2)!!.all.map { it.counterReceive })
        }
        inspectDatabase { db -> db.assertFreeSpaceIsClean() }
    }

    private fun inspectDatabase(block: (SupportSQLiteDatabase) -> Unit) {
        val database = SecureDatabase.open(context, SqlCipherRawKey.encode(dbKey))
        try {
            block(database.openHelper.writableDatabase)
        } finally {
            database.close()
        }
    }

    private fun SupportSQLiteDatabase.number(sql: String) = query(sql).use { it.moveToFirst(); it.getInt(0) }

    private fun SupportSQLiteDatabase.columns(table: String) = query("PRAGMA table_info($table)").use { rows ->
        buildList { while (rows.moveToNext()) add(rows.getString(1)) }
    }

    private fun SupportSQLiteDatabase.assertFreeSpaceIsClean() {
        assertEquals(0, number("PRAGMA freelist_count"))
        assertEquals(CLEANED_ID, number("PRAGMA application_id"))
    }
}
