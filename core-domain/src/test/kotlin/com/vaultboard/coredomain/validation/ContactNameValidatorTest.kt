package com.vaultboard.coredomain.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ContactNameValidatorTest {

    @Test
    fun emptyOrBlank_asksForName() {
        assertEquals("Enter the contact's name", ContactNameValidator.validate("", emptyList()))
        assertEquals("Enter the contact's name", ContactNameValidator.validate("      ", emptyList()))
    }

    @Test
    fun shortName_countsOnlyTrimmedCharacters() {
        assertEquals("Minimum 5 characters", ContactNameValidator.validate(" Ana  ", emptyList()))
    }

    @Test
    fun duplicate_ignoresCaseAndSpaces() {
        assertEquals(
            "A contact with this name already exists",
            ContactNameValidator.validate(" maria ", listOf("Maria"))
        )
    }

    @Test
    fun validName_hasNoError() {
        assertNull(ContactNameValidator.validate("Maria", listOf("Mario")))
    }
}
