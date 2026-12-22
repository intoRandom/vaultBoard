package com.vaultboard.coreui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldValidationTest {

    private var value = ""
    private fun field() = FieldValidation { if (value.isEmpty()) "Required" else null }

    @Test
    fun error_isHiddenUntilFirstAttempt_thenFollowsValue() {
        val field = field()
        assertNull(field.error)

        assertFalse(field.validate())
        assertEquals("Required", field.error)

        value = "ok"
        assertNull(field.error)
        assertTrue(field.validate())
    }

    @Test
    fun rejection_isShownUntilClearedOrRevalidated() {
        value = "wrong"
        val field = field()
        field.reject("Incorrect")
        assertEquals("Incorrect", field.error)

        field.clearRejection()
        assertNull(field.error)

        field.reject("Incorrect")
        assertTrue(field.validate())
        assertNull(field.error)
    }

    @Test
    fun validateAll_marksEveryInvalidField() {
        val first = field()
        val second = field()
        assertFalse(validateAll(first, second))
        assertEquals("Required", first.error)
        assertEquals("Required", second.error)
    }
}
