// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactVerificationController.kt

package com.vaultboard.feature.contacts

import com.vaultboard.corecrypto.SafetyNumber
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess

/** Verificación de un contacto comparando el código de seguridad (definitions.md §4). */
class ContactVerificationController(
    private val dataAccess: SecureDataAccess,
    private val mainDataController: MainDataController
) {

    /** Grupos de dígitos que deben verse iguales en los dos teléfonos. */
    suspend fun safetyNumber(contactId: Long, freshDbKeyForHigh: ByteArray? = null): List<String> =
        dataAccess.transaction(freshDbKeyForHigh) {
            val local = identity.get() ?: error("No identity found")
            val contact = contacts.getById(contactId) ?: error("Contacto no encontrado: $contactId")
            SafetyNumber.of(local.publicKey, contact.publicKey)
        }

    suspend fun setVerified(contactId: Long, verified: Boolean, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.setVerified(contactId, verified)
            mainDataController.setData(contacts = contacts.getAllSummaries())
        }
    }
}
