// core-session/src/main/kotlin/com/vaultboard/coresession/auth/PassphraseValidator.kt

package com.vaultboard.coresession.auth

enum class PassphraseIssue { LENGTH, UPPERCASE, LOWERCASE, DIGIT, SPECIAL }

/** Rules for a new passphrase. The UI turns violations into text. */
object PassphraseValidator {
    const val MIN_LENGTH = 12

    /** Empty if the passphrase meets everything. */
    fun issues(passphrase: String): List<PassphraseIssue> = buildList {
        if (passphrase.length < MIN_LENGTH) add(PassphraseIssue.LENGTH)
        if (passphrase.none { it.isUpperCase() }) add(PassphraseIssue.UPPERCASE)
        if (passphrase.none { it.isLowerCase() }) add(PassphraseIssue.LOWERCASE)
        if (passphrase.none { it.isDigit() }) add(PassphraseIssue.DIGIT)
        if (passphrase.all { it.isLetterOrDigit() }) add(PassphraseIssue.SPECIAL)
    }
}
