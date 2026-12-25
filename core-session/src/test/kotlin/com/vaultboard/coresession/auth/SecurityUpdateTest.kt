package com.vaultboard.coresession.auth

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.RatchetStateRepository
import com.vaultboard.coredomain.repository.SettingsRepository
import com.vaultboard.coredomain.repository.VaultRepository
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Corta el cambio de passphrase en cada punto: la que abra DB_KEY debe abrir siempre las claves propias. */
class SecurityUpdateTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class Crash : Exception()

    /** DB en memoria que, como la real, descarta los cambios de una transacción que no termina. */
    private class FakeDb : SecureTransaction, IdentityRepository, SettingsRepository {
        private var rows = mapOf<Int, StoredIdentity>()
        private var level: SecurityLevel? = null
        override val identity get() = this
        override val settings get() = this
        override val contacts: ContactRepository get() = error("no se usa")
        override val ratchetStates: RatchetStateRepository get() = error("no se usa")
        override val vault: VaultRepository get() = error("no se usa")
        override suspend fun get() = rows[0]
        override suspend fun getKem() = rows[1]
        override suspend fun save(identity: StoredIdentity) { rows = rows + (0 to identity) }
        override suspend fun saveKem(identity: StoredIdentity) { rows = rows + (1 to identity) }
        override suspend fun getSecurityLevel() = level
        override suspend fun setSecurityLevel(level: SecurityLevel) { this.level = level }

        suspend fun atomically(block: suspend SecureTransaction.() -> Unit) {
            val before = rows to level
            try {
                block()
            } catch (e: Exception) {
                rows = before.first
                level = before.second
                throw e
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO)
    private val cipher = PassphraseEnvelopeCipher()
    private val ownKeys = OwnKeyProtection()
    private val db = FakeDb()
    private lateinit var store: SecurityLevelStore
    private lateinit var update: SecurityUpdate

    private fun key(id: Int) = WrappedKeyMaterial(ByteArray(48) { id.toByte() }, ByteArray(12) { id.toByte() })
    private suspend fun own(id: Int, passphrase: String) =
        cipher.wrap(key(id), passphrase).let { StoredIdentity(byteArrayOf(id.toByte()), it.ciphertext, it.iv, it.salt) }

    @Before
    fun setUp() {
        store = SecurityLevelStore(
            PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("test.preferences_pb") }, folder.root
        )
        update = SecurityUpdate(store, ownKeys)
    }

    @After
    fun tearDown() = scope.cancel()

    private suspend fun start(level: SecurityLevel, passphrase: String) {
        db.save(own(1, passphrase))
        db.saveKem(own(2, passphrase))
        db.setSecurityLevel(level)
        store.writeSecurity(level, cipher.wrap(key(9), passphrase), pending = null)
    }

    private suspend fun change(level: SecurityLevel, old: String, new: String, beforeCommit: () -> Unit = {}) =
        db.atomically {
            update.apply(this, cipher.wrap(key(9), new), level, old, new)
            beforeCommit()
        }

    /** Lo que hace la app al desbloquear. */
    private suspend fun unlock(passphrase: String): Boolean {
        assertEquals(key(9), cipher.unwrap(store.readDbEnvelope()!!, passphrase))
        var finished = false
        db.atomically { finished = update.finishPending(this) }
        if (finished) store.clearPendingOwnKeys()
        return finished
    }

    private suspend fun assertProtectedBy(passphrase: String, level: SecurityLevel) {
        assertEquals(key(9), cipher.unwrap(store.readDbEnvelope()!!, passphrase))
        for ((id, own) in listOf(1 to db.get()!!, 2 to db.getKem()!!)) {
            val envelope = PassphraseEnvelope(own.envelopeCiphertext, own.envelopeIv, own.envelopeSalt)
            assertEquals(key(id), cipher.unwrap(envelope, passphrase))
            assertEquals(id, own.publicKey.single().toInt())
        }
        assertEquals(level, store.readAppLevel())
        assertEquals(level, db.getSecurityLevel())
    }

    @Test
    fun completedChange_leavesNothingPending() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        change(SecurityLevel.HIGH, "old", "new")
        store.clearPendingOwnKeys()
        assertProtectedBy("new", SecurityLevel.HIGH)
        assertFalse(unlock("new"))
    }

    @Test
    fun failureBeforeTheDecision_changesNothing() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        assertThrows(AEADBadTagException::class.java) {
            runBlocking { change(SecurityLevel.HIGH, "wrong", "new") }
        }
        assertFalse(unlock("old"))
        assertProtectedBy("old", SecurityLevel.MEDIUM)
    }

    @Test
    fun cutBeforeTheDbCommit_isCompletedOnUnlock() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        assertThrows(Crash::class.java) {
            runBlocking { change(SecurityLevel.HIGH, "old", "new") { throw Crash() } }
        }
        assertEquals(SecurityLevel.MEDIUM, db.getSecurityLevel()) // la DB se quedó atrás
        assertTrue(unlock("new"))
        assertProtectedBy("new", SecurityLevel.HIGH)
        assertFalse(unlock("new"))
    }

    @Test
    fun cutAfterTheDbCommit_isHarmless() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        change(SecurityLevel.HIGH, "old", "new") // sin llegar a borrar lo pendiente
        assertTrue(unlock("new"))
        assertProtectedBy("new", SecurityLevel.HIGH)
    }

    /** Low no pide passphrase: con el nivel antiguo y el sobre nuevo no se podría entrar. */
    @Test
    fun cutWhileLeavingOrEnteringLow_isCompletedOnUnlock() = runBlocking<Unit> {
        start(SecurityLevel.LOW, "")
        assertThrows(Crash::class.java) {
            runBlocking { change(SecurityLevel.MEDIUM, "", "new") { throw Crash() } }
        }
        assertEquals(SecurityLevel.MEDIUM, store.readAppLevel())
        assertTrue(unlock("new"))
        assertProtectedBy("new", SecurityLevel.MEDIUM)

        assertThrows(Crash::class.java) {
            runBlocking { change(SecurityLevel.LOW, "new", "") { throw Crash() } }
        }
        assertTrue(unlock(""))
        assertProtectedBy("", SecurityLevel.LOW)
    }

    @Test
    fun aNewChange_completesTheInterruptedOneFirst() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        assertThrows(Crash::class.java) {
            runBlocking { change(SecurityLevel.MEDIUM, "old", "new") { throw Crash() } }
        }
        change(SecurityLevel.HIGH, "new", "newest")
        store.clearPendingOwnKeys()
        assertProtectedBy("newest", SecurityLevel.HIGH)
    }
}
