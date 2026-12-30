package com.vaultboard.coresession.auth

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.InvitationRepository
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

/** Interrupts the passphrase change at every point: the one that opens DB_KEY must always open the own key. */
class SecurityUpdateTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class Crash : Exception()

    /** In-memory DB that, like the real one, discards the changes of a transaction that does not finish. */
    private class FakeDb : SecureTransaction, IdentityRepository, SettingsRepository {
        private var row: StoredIdentity? = null
        private var level: SecurityLevel? = null
        override val identity get() = this
        override val settings get() = this
        override val contacts: ContactRepository get() = error("not used")
        override val ratchetStates: RatchetStateRepository get() = error("not used")
        override val invitations: InvitationRepository get() = error("not used")
        override val vault: VaultRepository get() = error("not used")
        override suspend fun get() = row
        override suspend fun save(identity: StoredIdentity) { row = identity }
        override suspend fun getSecurityLevel() = level
        override suspend fun setSecurityLevel(level: SecurityLevel) { this.level = level }

        suspend fun atomically(block: suspend SecureTransaction.() -> Unit) {
            val before = row to level
            try {
                block()
            } catch (e: Exception) {
                row = before.first
                level = before.second
                throw e
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO)
    private val cipher = PassphraseEnvelopeCipher(FakeDeviceSecret)
    private val ownKeys = OwnKeyProtection(cipher)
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
        db.setSecurityLevel(level)
        store.writeSecurity(level, cipher.wrap(key(9), passphrase), pendingIdentity = null)
    }

    private suspend fun change(level: SecurityLevel, old: String, new: String, beforeCommit: () -> Unit = {}) =
        db.atomically {
            update.apply(this, cipher.wrap(key(9), new), level, old, new)
            beforeCommit()
        }

    /** What the app does when unlocking. */
    private suspend fun unlock(passphrase: String): Boolean {
        assertEquals(key(9), cipher.unwrap(store.readDbEnvelope()!!, passphrase))
        var finished = false
        db.atomically { finished = update.finishPending(this) }
        if (finished) store.clearPendingIdentity()
        return finished
    }

    private suspend fun assertProtectedBy(passphrase: String, level: SecurityLevel) {
        assertEquals(key(9), cipher.unwrap(store.readDbEnvelope()!!, passphrase))
        val own = db.get()!!
        val envelope = PassphraseEnvelope(own.envelopeCiphertext, own.envelopeIv, own.envelopeSalt)
        assertEquals(key(1), cipher.unwrap(envelope, passphrase))
        assertEquals(1, own.publicKey.single().toInt())
        assertEquals(level, store.readAppLevel())
        assertEquals(level, db.getSecurityLevel())
    }

    @Test
    fun completedChange_leavesNothingPending() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        change(SecurityLevel.HIGH, "old", "new")
        store.clearPendingIdentity()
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
        assertEquals(SecurityLevel.MEDIUM, db.getSecurityLevel()) // the DB fell behind
        assertTrue(unlock("new"))
        assertProtectedBy("new", SecurityLevel.HIGH)
        assertFalse(unlock("new"))
    }

    @Test
    fun cutAfterTheDbCommit_isHarmless() = runBlocking<Unit> {
        start(SecurityLevel.MEDIUM, "old")
        change(SecurityLevel.HIGH, "old", "new") // without getting to clear what was pending
        assertTrue(unlock("new"))
        assertProtectedBy("new", SecurityLevel.HIGH)
    }

    /** Low does not ask for a passphrase: with the old level and the new envelope, entry would be impossible. */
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
        store.clearPendingIdentity()
        assertProtectedBy("newest", SecurityLevel.HIGH)
    }
}
