// core-session/src/main/kotlin/com/vaultboard/coresession/ui/UserMessages.kt

package com.vaultboard.coresession.ui

import android.content.res.Resources
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.annotation.StringRes
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.PassphraseIssue
import com.vaultboard.coresession.auth.PassphraseValidator

/**
 * Único lugar que convierte excepciones en texto para el usuario. Nunca se muestra e.message: es
 * técnico, no se traduce y podría contener datos.
 */
@StringRes
fun Throwable.userMessage(): Int = when (this) {
    is KeyPermanentlyInvalidatedException -> R.string.error_key_invalidated
    else -> R.string.error_generic
}

@StringRes
fun SecurityLevel.label(): Int = when (this) {
    SecurityLevel.LOW -> R.string.level_low
    SecurityLevel.MEDIUM -> R.string.level_medium
    SecurityLevel.HIGH -> R.string.level_high
}

internal fun Resources.newPassphraseError(passphrase: String): String? {
    if (passphrase.isEmpty()) return getString(R.string.passphrase_error_new_required)
    val missing = PassphraseValidator.issues(passphrase).map {
        when (it) {
            PassphraseIssue.LENGTH -> getString(R.string.passphrase_missing_length, PassphraseValidator.MIN_LENGTH)
            PassphraseIssue.UPPERCASE -> getString(R.string.passphrase_missing_uppercase)
            PassphraseIssue.LOWERCASE -> getString(R.string.passphrase_missing_lowercase)
            PassphraseIssue.DIGIT -> getString(R.string.passphrase_missing_digit)
            PassphraseIssue.SPECIAL -> getString(R.string.passphrase_missing_special)
        }
    }
    return if (missing.isEmpty()) null else getString(R.string.passphrase_error_missing, missing.joinToString(", "))
}

internal fun Resources.confirmationError(passphrase: String, confirmation: String): String? = when {
    confirmation.isEmpty() -> getString(R.string.passphrase_error_confirm_required)
    confirmation != passphrase -> getString(R.string.passphrase_error_mismatch)
    else -> null
}
