// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/SecurityChange.kt

package com.vaultboard.feature.settings

import com.vaultboard.coredomain.model.SecurityLevel

/** What the screen asks for, given the current level, the chosen one and the "Use a new passphrase" checkbox. */
data class SecurityChange(
    val current: SecurityLevel,
    val target: SecurityLevel,
    val newPassphraseChecked: Boolean
) {
    /** There is only a choice if a passphrase already exists and the chosen level also uses it. */
    val offersNewPassphrase: Boolean
        get() = current != SecurityLevel.LOW && target != SecurityLevel.LOW

    val asksNewPassphrase: Boolean
        get() = target != SecurityLevel.LOW && (current == SecurityLevel.LOW || newPassphraseChecked)

    val hasChanges: Boolean
        get() = current != target || asksNewPassphrase

    /** Passphrase everything is wrapped with again. */
    fun resultingPassphrase(currentPassphrase: String, newPassphrase: String?): String = when {
        target == SecurityLevel.LOW -> ""
        asksNewPassphrase -> requireNotNull(newPassphrase)
        else -> currentPassphrase
    }
}
