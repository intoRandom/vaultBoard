// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactVerificationController.kt

package com.vaultboard.feature.contacts

import com.vaultboard.corecrypto.SafetyNumber
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess

/** Verification of a contact by comparing the security code (docs/design.md §4). */
class ContactVerificationController(
    private val dataAccess: SecureDataAccess,
    private val mainDataController: MainDataController
) {

    /** Groups of digits that must look the same on both phones. */
    suspend fun safetyNumber(contactId: Long, freshDbKeyForHigh: ByteArray? = null): List<String> =
        dataAccess.transaction(freshDbKeyForHigh) {
            val local = identity.get() ?: error("No identity found")
            val contact = contacts.getById(contactId) ?: error("Contact not found: $contactId")
            SafetyNumber.of(local.publicKey, contact.publicKey)
        }

    suspend fun setVerified(contactId: Long, verified: Boolean, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.setVerified(contactId, verified)
            mainDataController.refresh(this)
        }
    }
}
