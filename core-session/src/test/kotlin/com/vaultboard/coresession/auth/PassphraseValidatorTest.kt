package com.vaultboard.coresession.auth

import org.junit.Assert.assertEquals
import org.junit.Test

class PassphraseValidatorTest {

    @Test
    fun issues_listsEverythingMissing() {
        assertEquals(
            listOf(
                PassphraseIssue.LENGTH,
                PassphraseIssue.UPPERCASE,
                PassphraseIssue.DIGIT,
                PassphraseIssue.SPECIAL
            ),
            PassphraseValidator.issues("abc")
        )
    }

    @Test
    fun issues_isEmptyForValidPassphrase() {
        assertEquals(emptyList<PassphraseIssue>(), PassphraseValidator.issues("Abcdefghij1!"))
    }
}
