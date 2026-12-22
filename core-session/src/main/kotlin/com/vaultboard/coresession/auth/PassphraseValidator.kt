// core-session/src/main/kotlin/com/vaultboard/coresession/auth/PassphraseValidator.kt

package com.vaultboard.coresession.auth

/** Reglas de una passphrase nueva. Cada función devuelve el mensaje de error, o null si es válida. */
object PassphraseValidator {
    private const val MIN_LENGTH = 12

    const val REQUIREMENTS =
        "At least $MIN_LENGTH characters, with uppercase, lowercase, a digit and a special character."

    fun validateNew(passphrase: String): String? {
        if (passphrase.isEmpty()) return "Enter a passphrase"
        val missing = buildList {
            if (passphrase.length < MIN_LENGTH) add("$MIN_LENGTH characters or more")
            if (passphrase.none { it.isUpperCase() }) add("an uppercase letter")
            if (passphrase.none { it.isLowerCase() }) add("a lowercase letter")
            if (passphrase.none { it.isDigit() }) add("a digit")
            if (passphrase.all { it.isLetterOrDigit() }) add("a special character")
        }
        return if (missing.isEmpty()) null else "Missing: ${missing.joinToString(", ")}"
    }

    fun validateConfirmation(passphrase: String, confirmation: String): String? = when {
        confirmation.isEmpty() -> "Repeat the passphrase"
        confirmation != passphrase -> "Passphrases don't match"
        else -> null
    }
}
