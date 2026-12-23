// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactMessages.kt

package com.vaultboard.feature.contacts

import android.content.res.Resources
import androidx.annotation.StringRes
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.validation.ContactNameError
import com.vaultboard.coredomain.validation.ContactNameValidator
import com.vaultboard.corei18n.R

internal fun Resources.contactNameError(name: String, existingNames: List<String>): String? =
    when (ContactNameValidator.validate(name, existingNames)) {
        ContactNameError.REQUIRED -> getString(R.string.contact_name_error_required)
        ContactNameError.TOO_SHORT -> getString(R.string.contact_name_error_short, ContactNameValidator.MIN_LENGTH)
        ContactNameError.DUPLICATE -> getString(R.string.contact_name_error_duplicate)
        null -> null
    }

@StringRes
internal fun RatchetMode.title(): Int = when (this) {
    RatchetMode.SYMMETRIC -> R.string.encryption_standard
    RatchetMode.POST_QUANTUM -> R.string.encryption_post_quantum
}

@StringRes
internal fun RatchetMode.description(): Int = when (this) {
    RatchetMode.SYMMETRIC -> R.string.encryption_standard_description
    RatchetMode.POST_QUANTUM -> R.string.encryption_post_quantum_description
}
