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

/** Los nombres de contactos y las invitaciones no sobreviven a la sesión. */
class MainDataControllerTest {

    private val alarm = object : TimeoutAlarm {
        override fun schedule(deadline: Long, onTime: () -> Unit) = Unit
        override fun cancel() = Unit
    }
    private val vault = SessionVault(SessionGuard(LockTime::default, alarm) { 0L }).apply { setLevel(SecurityLevel.HIGH) }
    private val access = SecureDataAccess(vault) { FakeSession() }
    private val controller = MainDataController(access).also { vault.onLocked = it::clear }
    private val key = ByteArray(32)

    /** Solo sabe devolver una invitación: basta para distinguir cargado de vacío. */
    private class FakeSession : SecureStoreSession {
        private inline fun <reified T> returning(value: Any): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> value } as T

        override val contacts = returning<ContactRepository>(emptyList<Any>())
        override val invitations = returning<InvitationRepository>(
            listOf(InvitationSummary(1, RatchetMode.entries.first(), InvitationPeriod(0, 1)))
        )
        override val ratchetStates get() = error("no se usa")
        override val identity get() = error("no se usa")
        override val settings get() = error("no se usa")
        override val vault get() = error("no se usa")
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

    /** La operación termina aunque se bloquee: no debe volver a dejar los datos en memoria. */
    @Test
    fun lockDuringAnOperation_doesNotBringTheDataBack() = runBlocking<Unit> {
        load(before = { vault.invalidate(LockReason.LEFT_APP) })
        assertLoaded(false)
        load() // la siguiente sesión sí los carga
        assertLoaded(true)
    }

    @Test
    fun lockWhileWaitingForAnotherOperation_doesNotBringTheDataBack() = runBlocking<Unit> {
        val firstStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = launch { access.transaction(key) { firstStarted.complete(Unit); release.await() } }
        firstStarted.await()
        val waiting = launch { load() }
        kotlinx.coroutines.yield() // llega a pedir turno
        vault.invalidate(LockReason.LEFT_APP)
        release.complete(Unit)
        first.join()
        waiting.join()
        assertLoaded(false)
    }
}
