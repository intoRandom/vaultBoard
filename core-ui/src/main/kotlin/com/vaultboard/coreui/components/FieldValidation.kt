// core-ui/src/main/kotlin/com/vaultboard/coreui/components/FieldValidation.kt

package com.vaultboard.coreui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue

/**
 * Validation of a form field. The error does not appear while the user types for the first time: it is
 * shown when they try to continue and, from then on, it updates live until corrected.
 *
 * Usage rule: the action button is always enabled and calls [validateAll]; a disabled button (or one that
 * does nothing) does not explain what is missing.
 */
@Stable
class FieldValidation internal constructor(private val currentRuleError: () -> String?) {

    private var attempted by mutableStateOf(false)
    private var rejection by mutableStateOf<String?>(null)

    /** Message to show under the field, or null. */
    val error: String?
        get() = rejection ?: if (attempted) currentRuleError() else null

    fun validate(): Boolean {
        attempted = true
        rejection = null
        return currentRuleError() == null
    }

    /** Error only known after processing the value (e.g. incorrect passphrase). */
    fun reject(message: String) {
        rejection = message
    }

    internal fun clearRejection() {
        rejection = null
    }
}

/** [rule] returns the error message, or null if the value is valid. */
@Composable
fun rememberFieldValidation(value: String, rule: (String) -> String?): FieldValidation {
    val currentValue by rememberUpdatedState(value)
    val currentRule by rememberUpdatedState(rule)
    val validation = remember { FieldValidation { currentRule(currentValue) } }
    // The rejection belongs to the submitted value: it stops applying once edited.
    LaunchedEffect(value) { validation.clearRejection() }
    return validation
}

/** Validates all of them (without stopping at the first) to show every error at once. */
fun validateAll(vararg fields: FieldValidation): Boolean = fields.map { it.validate() }.all { it }
