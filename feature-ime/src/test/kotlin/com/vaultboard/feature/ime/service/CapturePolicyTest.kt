package com.vaultboard.feature.ime.service

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapturePolicyTest {

    private fun block(
        strict: Boolean? = false,
        inOwnUi: Boolean = false,
        passwordField: Boolean = false,
        clipboardOpen: Boolean = false
    ) = CapturePolicy.shouldBlock(strict, inOwnUi, passwordField, clipboardOpen)

    @Test
    fun byDefault_blocksOnlySensitiveMoments() {
        assertFalse(block())
        assertTrue(block(inOwnUi = true))
        assertTrue(block(passwordField = true))
        assertTrue(block(clipboardOpen = true))
    }

    @Test
    fun strictOrUnknownPreference_alwaysBlocks() {
        assertTrue(block(strict = true))
        assertTrue(block(strict = null))
    }

    @Test
    fun passwordFields_areDetectedByClassAndVariation() {
        val text = InputType.TYPE_CLASS_TEXT
        val number = InputType.TYPE_CLASS_NUMBER
        assertTrue(CapturePolicy.isPasswordField(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(CapturePolicy.isPasswordField(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(CapturePolicy.isPasswordField(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(CapturePolicy.isPasswordField(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD))

        assertFalse(CapturePolicy.isPasswordField(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(CapturePolicy.isPasswordField(text or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(CapturePolicy.isPasswordField(number))
        assertFalse(CapturePolicy.isPasswordField(InputType.TYPE_NULL))
    }
}
