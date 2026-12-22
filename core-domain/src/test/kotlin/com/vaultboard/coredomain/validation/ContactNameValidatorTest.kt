package com.vaultboard.coredomain.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ContactNameValidatorTest {

    @Test
    fun emptyOrBlank_asksForName() {
        assertEquals(ContactNameError.REQUIRED, ContactNameValidator.validate("", emptyList()))
        assertEquals(ContactNameError.REQUIRED, ContactNameValidator.validate("      ", emptyList()))
    }

    @Test
    fun shortName_countsOnlyTrimmedCharacters() {
        assertEquals(ContactNameError.TOO_SHORT, ContactNameValidator.validate(" Ana  ", emptyList()))
    }

    @Test
    fun duplicate_ignoresCaseAndSpaces() {
        assertEquals(
            ContactNameError.DUPLICATE,
            ContactNameValidator.validate(" maria ", listOf("Maria"))
        )
    }

    @Test
    fun validName_hasNoError() {
        assertNull(ContactNameValidator.validate("Maria", listOf("Mario")))
    }
}
