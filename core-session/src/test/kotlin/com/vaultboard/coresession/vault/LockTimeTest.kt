package com.vaultboard.coresession.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTimeTest {

    @Test
    fun defaults_areAnOption() {
        LockTime.entries.forEach { assertTrue(it.name, it.default in it.options) }
    }

    @Test
    fun missingOrUnknownValues_useTheDefault() {
        LockTime.entries.forEach {
            assertEquals(it.default, it.validOrDefault(null))
            assertEquals(it.default, it.validOrDefault(0))
            assertEquals(it.default, it.validOrDefault(Long.MAX_VALUE))
            assertEquals(it.options.last(), it.validOrDefault(it.options.last()))
        }
    }
}
