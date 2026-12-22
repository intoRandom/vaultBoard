// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/SecurityChange.kt

package com.vaultboard.feature.settings

import com.vaultboard.coredomain.model.SecurityLevel

/** Qué pide la pantalla según el nivel actual, el elegido y la casilla "Use a new passphrase". */
data class SecurityChange(
    val current: SecurityLevel,
    val target: SecurityLevel,
    val newPassphraseChecked: Boolean
) {
    /** Solo hay elección si ya existe una passphrase y el nivel elegido también la usa. */
    val offersNewPassphrase: Boolean
        get() = current != SecurityLevel.LOW && target != SecurityLevel.LOW

    val asksNewPassphrase: Boolean
        get() = target != SecurityLevel.LOW && (current == SecurityLevel.LOW || newPassphraseChecked)

    val hasChanges: Boolean
        get() = current != target || asksNewPassphrase

    /** Passphrase con la que se vuelve a envolver todo. */
    fun resultingPassphrase(currentPassphrase: String, newPassphrase: String?): String = when {
        target == SecurityLevel.LOW -> ""
        asksNewPassphrase -> requireNotNull(newPassphrase)
        else -> currentPassphrase
    }
}
