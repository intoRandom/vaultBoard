package com.vaultboard.corestorage

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultboard.coredomain.data.SecureStoreSession
import com.vaultboard.coredomain.model.SecurityLevel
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
 * Parte de cada versión anterior, creada con su esquema de `schemas/` y cifrada como en la app. Un
 * fallo aquí dejaría a los usuarios sin poder entrar tras actualizar.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    // Contexto del APK de test (com.vaultboard.corestorage.test): nunca toca los datos de la app.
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

    /** Abre con el mismo código que usa la app. */
    private fun openMigrated(block: suspend SecureStoreSession.() -> Unit) = runBlocking<Unit> {
        RoomSecureStoreOpener(context).open(dbKey).use { it.block() }
    }

    @Test
    fun everyOldVersion_reachesTheCurrentSchema_keepingIdentityAndLevel() {
        for (version in 1 until SecureDatabase.VERSION) {
            createDatabase(
                version,
                "INSERT INTO identity VALUES (0, x'0A', x'0B', x'0C', x'0D', x'0E', x'0F')",
                "INSERT INTO app_settings VALUES (0, ${SecurityLevel.HIGH.ordinal})"
            )
            helper.runMigrationsAndValidate(SecureDatabase.DB_NAME, SecureDatabase.VERSION, true, *ALL_MIGRATIONS).close()
            openMigrated {
                val stored = identity.get()!!
                val fields = with(stored) {
                    listOf(publicKey, innerCiphertext, innerIv, envelopeCiphertext, envelopeIv, envelopeSalt)
                }
                assertEquals("v$version", (0x0A..0x0F).toList(), fields.map { it.single().toInt() })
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
            val state = ratchetStates.getByContactId(1)!!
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
            val state = ratchetStates.getByContactId(1)!!
            assertEquals(5L, state.counterSend)
            assertEquals(0x0B, state.answered!!.responseNonceFor(byteArrayOf(0x0A))!!.single().toInt())
        }
    }
}
