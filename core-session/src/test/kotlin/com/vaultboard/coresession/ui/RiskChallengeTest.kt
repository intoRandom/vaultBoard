package com.vaultboard.coresession.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskChallengeTest {

    private val challenge = RiskChallenge(listOf("lantern", "harbor", "meadow"))

    @Test
    fun acceptsTheWord_ignoringCaseAndSpaces() {
        assertTrue(challenge.matches(challenge.word))
        assertTrue(challenge.matches(" ${challenge.word.uppercase()} "))
    }

    @Test
    fun rejectsAnythingElse() {
        assertFalse(challenge.matches(""))
        assertFalse(challenge.matches(challenge.word.drop(1)))
        assertFalse(challenge.matches("${challenge.word} harbor"))
    }

    @Test
    fun renewing_alwaysChangesTheWord() {
        repeat(20) {
            val previous = challenge.word
            challenge.renew()
            assertNotEquals(previous, challenge.word)
        }
    }
}
