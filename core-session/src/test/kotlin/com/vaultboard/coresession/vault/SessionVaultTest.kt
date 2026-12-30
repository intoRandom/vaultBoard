package com.vaultboard.coresession.vault

import com.vaultboard.coredomain.model.SecurityLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionVaultTest {

    private var now = 1_000L

    /** Only notifies when the test wants it to: by default, the alarm never arrives. */
    private val alarm = object : TimeoutAlarm {
        var deadline: Long? = null
        var onTime: () -> Unit = {}
        override fun schedule(deadline: Long, onTime: () -> Unit) {
            this.deadline = deadline
            this.onTime = onTime
        }
        override fun cancel() {
            deadline = null
        }
    }
    private val guard = SessionGuard({ it.default }, alarm, { now })
    private val vault = SessionVault(guard).apply { setLevel(SecurityLevel.MEDIUM) }

    private val inactivity = LockTime.INACTIVITY.default
    private val keyboard = LockTime.KEYBOARD_SESSION.default

    private fun newKey() = ByteArray(32) { 7 }
    private fun unlock() = assertTrue(vault.adoptUnlockedDbKey(newKey(), vault.lockCount))
    private fun use(key: ByteArray? = null) = runBlocking { vault.withDbKey(key) { it.first().toInt() } }

    @Test
    fun loginInterruptedByALock_isRejected_andItsKeyErased() {
        val started = vault.lockCount
        vault.invalidate(LockReason.LEFT_APP)
        val key = newKey()
        assertFalse(vault.adoptUnlockedDbKey(key, started))
        assertTrue(key.all { it == 0.toByte() })
        assertFalse(vault.isSessionActive.value)
        assertThrows(IllegalStateException::class.java) { use() }
        unlock() // the next attempt is valid
        assertEquals(7, use())
    }

    @Test
    fun anOpenSession_alwaysHasATimeLimit() {
        assertNull(alarm.deadline)
        unlock()
        assertEquals(now + inactivity, alarm.deadline)
    }

    @Test
    fun expiredSession_isNotRenewedByUse_evenIfTheAlarmIsLate() {
        unlock()
        now += inactivity - 1
        assertEquals(7, use()) // activity renews it
        now += inactivity
        assertThrows(LockedException::class.java) { use() }
        assertFalse(vault.isSessionActive.value)
        assertNull(alarm.deadline)
    }

    @Test
    fun expiredSession_isNotRevivedByAnotherScreen() {
        val changes = listOf<() -> Unit>(
            guard::enterForegroundContext, guard::enterImeBackgroundContext, guard::resetTimer, guard::pause
        )
        for (change in changes) {
            unlock()
            now += inactivity
            change()
            assertFalse(vault.isSessionActive.value)
            guard.resume()
        }
    }

    @Test
    fun high_alsoExpires() {
        vault.setLevel(SecurityLevel.HIGH)
        guard.enterForegroundContext()
        assertEquals(7, use(newKey()))
        now += inactivity
        assertThrows(LockedException::class.java) { use(newKey()) }
    }

    @Test
    fun earlyAlarm_doesNotLock_andOnTimeItDoes() {
        unlock()
        alarm.onTime()
        assertTrue(vault.isSessionActive.value)
        now += inactivity
        alarm.onTime()
        assertFalse(vault.isSessionActive.value)
    }

    @Test
    fun duringAnException_theTimeDoesNotCount() {
        unlock()
        guard.pause()
        now += inactivity * 2
        assertFalse(guard.expireIfDue())
        guard.resume()
        assertEquals(now + inactivity, alarm.deadline)
        assertEquals(7, use())
    }

    @Test
    fun keyboardTime_onlyForTheAppThatHasTheSession() {
        vault.registerHost("com.vaultboard.app")
        unlock()
        assertFalse(vault.isHost("com.google.android.documentsui")) // the picker is not a host
        assertFalse(vault.isHost(null))

        vault.registerHost("chat")
        assertFalse(vault.isSessionActive.value)
        unlock()
        assertTrue(vault.isHost("chat"))
        guard.enterImeBackgroundContext()
        assertEquals(now + keyboard, alarm.deadline)
    }
}
