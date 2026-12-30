package com.vaultboard.coresession.data

import com.vaultboard.coredomain.data.SecureStoreSession
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.InvitationPeriod
import com.vaultboard.coredomain.model.InvitationSummary
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.InvitationRepository
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.LockTime
import com.vaultboard.coresession.vault.SessionGuard
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.coresession.vault.TimeoutAlarm
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Contact names and invitations don't outlive the session. */
class MainDataControllerTest {

    private val alarm = object : TimeoutAlarm {
        override fun schedule(deadline: Long, onTime: () -> Unit) = Unit
        override fun cancel() = Unit
    }
    private val vault = SessionVault(SessionGuard(LockTime::default, alarm) { 0L }).apply { setLevel(SecurityLevel.HIGH) }
    private val access = SecureDataAccess(vault) { FakeSession() }
    private val controller = MainDataController(access).also { vault.onLocked = it::clear }
    private val key = ByteArray(32)

    /** It can only return one invitation: enough to tell loaded from empty. */
    private class FakeSession : SecureStoreSession {
        private inline fun <reified T> returning(value: Any): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> value } as T

        override val contacts = returning<ContactRepository>(emptyList<Any>())
        override val invitations = returning<InvitationRepository>(
            listOf(InvitationSummary(1, RatchetMode.entries.first(), InvitationPeriod(0, 1)))
        )
        override val ratchetStates get() = error("not used")
        override val identity get() = error("not used")
        override val settings get() = error("not used")
        override val vault get() = error("not used")
        override suspend fun <T> atomically(block: suspend SecureTransaction.() -> T): T = block()
        override fun close() = Unit
    }

    private suspend fun load(before: suspend () -> Unit = {}) = access.transaction(key) {
        before()
        controller.refresh(this)
    }

    private fun assertLoaded(loaded: Boolean) =
        assertEquals(if (loaded) 1 else 0, controller.data.value.invitations.size)

    @Test
    fun anyLock_clearsTheData() = runBlocking<Unit> {
        for (reason in LockReason.entries) {
            load()
            assertLoaded(true)
            vault.invalidate(reason)
            assertLoaded(false)
        }
    }

    /** The operation finishes even if it is locked: it must not leave the data in memory again. */
    @Test
    fun lockDuringAnOperation_doesNotBringTheDataBack() = runBlocking<Unit> {
        load(before = { vault.invalidate(LockReason.LEFT_APP) })
        assertLoaded(false)
        load() // the next session does load them
        assertLoaded(true)
    }

    @Test
    fun lockWhileWaitingForAnotherOperation_doesNotBringTheDataBack() = runBlocking<Unit> {
        val firstStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = launch { access.transaction(key) { firstStarted.complete(Unit); release.await() } }
        firstStarted.await()
        val waiting = launch { load() }
        kotlinx.coroutines.yield() // it gets to ask for its turn
        vault.invalidate(LockReason.LEFT_APP)
        release.complete(Unit)
        first.join()
        waiting.join()
        assertLoaded(false)
    }
}
