package com.android.inputmethod.latin

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nada de lo escrito en vaultBoard se sugiere, se corrige ni se aprende, declare lo que declare el campo. */
class InputAttributesTest {

    private val own = "com.vaultboard.app"

    private fun attributesIn(app: String) = InputAttributes(
        EditorInfo().apply {
            packageName = app
            privateImeOptions = ""
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
        },
        false,
        own
    )

    @Test
    fun ownScreens_disableSuggestionsCorrectionAndLearning() {
        val attributes = attributesIn(own)
        assertTrue(attributes.mIsHostApp)
        assertFalse(attributes.mShouldShowSuggestions)
        assertTrue(attributes.mInputTypeNoAutoCorrect)
        assertTrue(attributes.mNoPersonalizedLearning)
    }

    @Test
    fun otherApps_keepThem() {
        val attributes = attributesIn("org.example.chat")
        assertFalse(attributes.mIsHostApp)
        assertTrue(attributes.mShouldShowSuggestions)
        assertEquals(false, attributes.mInputTypeNoAutoCorrect)
        assertFalse(attributes.mNoPersonalizedLearning)
    }
}
