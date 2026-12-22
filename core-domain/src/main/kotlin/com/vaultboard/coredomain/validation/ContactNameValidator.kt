// core-domain/src/main/kotlin/com/vaultboard/coredomain/validation/ContactNameValidator.kt

package com.vaultboard.coredomain.validation

object ContactNameValidator {
    private const val MIN_LENGTH = 5

    /** Mensaje de error, o null si el nombre es válido. Ignora espacios en los extremos y mayúsculas. */
    fun validate(name: String, existingNames: List<String>): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Enter the contact's name"
            trimmed.length < MIN_LENGTH -> "Minimum $MIN_LENGTH characters"
            existingNames.any { it.equals(trimmed, ignoreCase = true) } -> "A contact with this name already exists"
            else -> null
        }
    }
}
