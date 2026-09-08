// app/src/main/kotlin/com/securekeyboard/app/session/PassphraseValidator.kt

package com.securekeyboard.app.session

object PassphraseValidator {

    private const val MIN_LENGTH = 12

    fun validate(passphrase: String, confirmation: String): List<String> {
        val errors = mutableListOf<String>()

        if (passphrase != confirmation) errors.add("Las contraseñas no coinciden")
        if (passphrase.length < MIN_LENGTH) errors.add("Mínimo $MIN_LENGTH caracteres")
        if (passphrase.none { it.isUpperCase() }) errors.add("Requiere al menos una mayúscula")
        if (passphrase.none { it.isLowerCase() }) errors.add("Requiere al menos una minúscula")
        if (passphrase.none { it.isDigit() }) errors.add("Requiere al menos un número")
        if (passphrase.none { !it.isLetterOrDigit() })
                errors.add("Requiere al menos un carácter especial")

        return errors
    }
}
