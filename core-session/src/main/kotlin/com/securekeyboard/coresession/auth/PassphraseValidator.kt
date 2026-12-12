// core-session/src/main/kotlin/com/securekeyboard/coresession/auth/PassphraseValidator.kt

package com.securekeyboard.coresession.auth

object PassphraseValidator {
    private const val MIN_LENGTH = 12

    fun validate(passphrase: String, confirmation: String): List<String> {
        val errors = mutableListOf<String>()

        if (passphrase != confirmation) errors.add("Passphrases don't match")
        if (passphrase.length < MIN_LENGTH) errors.add("Minimum $MIN_LENGTH characters")
        if (passphrase.none { it.isUpperCase() })
                errors.add("Requires at least one uppercase letter")
        if (passphrase.none { it.isLowerCase() })
                errors.add("Requires at least one lowercase letter")
        if (passphrase.none { it.isDigit() }) errors.add("Requires at least one digit")
        if (passphrase.none { !it.isLetterOrDigit() })
                errors.add("Requires at least one special character")

        return errors
    }
} 
