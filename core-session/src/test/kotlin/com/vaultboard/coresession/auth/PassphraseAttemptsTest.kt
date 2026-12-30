package com.vaultboard.coresession.auth

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PassphraseAttemptsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO)
    private lateinit var store: SecurityLevelStore

    @Before
    fun open() {
        val file = folder.root.resolve("level.preferences_pb")
        store = SecurityLevelStore(PreferenceDataStoreFactory.create(scope = scope) { file }, folder.root)
    }

    @After
    fun close() = scope.cancel()

    private fun at(seconds: Long) = seconds * 1_000

    private fun waitAfter(failed: Int, now: Long = at(0)) = PassphraseAttempts(failed, at(0)).waitMs(now) / 1_000

    @Test
    fun waits_startAfterThreeAttempts_andGrowUpToFifteenMinutes() {
        assertEquals(
            listOf(0L, 0L, 30L, 60L, 300L, 900L, 900L),
            listOf(1, 2, 3, 4, 5, 6, 500).map { waitAfter(it) }
        )
        assertEquals(10L, waitAfter(3, at(20)))
        assertEquals(0L, waitAfter(3, at(30)))
    }

    @Test
    fun rebooting_startsTheWaitAgain() {
        val last = PassphraseAttempts(failed = 8, lastElapsed = at(10_000))
        assertEquals(890_000L, last.waitMs(at(10)))
        assertEquals(0L, last.waitMs(at(900)))
    }

    /** Right after turning on, the clock may pass that of the last attempt without the restart being noticed. */
    @Test
    fun anUnnoticedReboot_neverShortensTheWait() {
        val last = PassphraseAttempts(failed = 8, lastElapsed = at(600))
        for (sinceBoot in 0L..1_500L) {
            assertTrue(last.waitMs(at(sinceBoot)) >= at((900 - sinceBoot).coerceAtLeast(0)))
        }
        assertEquals(0L, last.waitMs(at(1_500))) // at most, twice the longest wait
    }

    @Test
    fun anAttemptCounts_beforeKnowingItsResult() = runBlocking<Unit> {
        repeat(3) { store.beginPassphraseAttempt(at(100)) }
        assertEquals(3, store.readPassphraseAttempts().failed)

        val blocked = assertThrows(TooManyAttemptsException::class.java) {
            runBlocking { store.beginPassphraseAttempt(at(110)) }
        }
        assertEquals(20_000L, blocked.waitMs)
        assertEquals(3, store.readPassphraseAttempts().failed) // insisting does not extend the wait

        store.beginPassphraseAttempt(at(130))
        assertEquals(60_000L, store.readPassphraseAttempts().waitMs(at(130)))
    }

    @Test
    fun aCorrectPassphrase_clearsTheCount() = runBlocking<Unit> {
        repeat(3) { store.beginPassphraseAttempt(at(100)) }
        store.clearPassphraseAttempts()
        assertEquals(0, store.readPassphraseAttempts().failed)
        store.beginPassphraseAttempt(at(100))
    }
}
