// core-domain/src/main/kotlin/com/vaultboard/coredomain/validation/ContactNameValidator.kt

package com.vaultboard.coredomain.validation

enum class ContactNameError { REQUIRED, TOO_SHORT, DUPLICATE }

object ContactNameValidator {
    const val MIN_LENGTH = 5

    /** null si el nombre es válido. Ignora espacios en los extremos y mayúsculas. */
    fun validate(name: String, existingNames: List<String>): ContactNameError? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> ContactNameError.REQUIRED
            trimmed.length < MIN_LENGTH -> ContactNameError.TOO_SHORT
            existingNames.any { it.equals(trimmed, ignoreCase = true) } -> ContactNameError.DUPLICATE
            else -> null
        }
    }
}
