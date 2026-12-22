package com.vaultboard.coresession.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PassphraseValidatorTest {

    @Test
    fun validateNew_listsEverythingMissing() {
        assertEquals("Enter a passphrase", PassphraseValidator.validateNew(""))
        assertEquals(
            "Missing: 12 characters or more, an uppercase letter, a digit, a special character",
            PassphraseValidator.validateNew("abc")
        )
        assertNull(PassphraseValidator.validateNew("Abcdefghij1!"))
    }

    @Test
    fun validateConfirmation_requiresSameValue() {
        assertEquals("Repeat the passphrase", PassphraseValidator.validateConfirmation("a", ""))
        assertEquals("Passphrases don't match", PassphraseValidator.validateConfirmation("a", "b"))
        assertNull(PassphraseValidator.validateConfirmation("a", "a"))
    }
}
