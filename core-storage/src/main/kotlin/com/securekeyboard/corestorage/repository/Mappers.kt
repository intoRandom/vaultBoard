// core-storage/src/main/kotlin/com/securekeyboard/corestorage/repository/Mappers.kt

package com.securekeyboard.corestorage.repository

import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.ContactSummary
import com.securekeyboard.coredomain.model.RatchetMode
import com.securekeyboard.coredomain.model.RatchetState
import com.securekeyboard.coredomain.model.StoredIdentity
import com.securekeyboard.corestorage.dao.ContactSummaryRow
import com.securekeyboard.corestorage.entities.ContactEntity
import com.securekeyboard.corestorage.entities.IdentityEntity
import com.securekeyboard.corestorage.entities.RatchetStateEntity

private fun ratchetModeOf(code: Int): RatchetMode =
    RatchetMode.fromCode(code) ?: error("ratchetMode desconocido en DB: $code")

internal fun ContactEntity.toDomain() =
    Contact(id = id, name = name, publicKey = publicKey, fingerprint = fingerprint, ratchetMode = ratchetModeOf(ratchetMode))

internal fun Contact.toEntity() =
    ContactEntity(id = id, name = name, publicKey = publicKey, fingerprint = fingerprint, ratchetMode = ratchetMode.code)

internal fun ContactSummaryRow.toDomain() =
    ContactSummary(id = id, name = name, ratchetMode = ratchetModeOf(ratchetMode))

internal fun RatchetStateEntity.toDomain() =
    RatchetState(contactId, chainKeySend, chainKeyReceive, counterSend, counterReceive)

internal fun RatchetState.toEntity() =
    RatchetStateEntity(contactId, chainKeySend, chainKeyReceive, counterSend, counterReceive)

internal fun IdentityEntity.toDomain() =
    StoredIdentity(publicKey, innerCiphertext, innerIv, envelopeCiphertext, envelopeIv, envelopeSalt)

internal fun StoredIdentity.toEntity() =
    IdentityEntity(
        publicKey = publicKey,
        innerCiphertext = innerCiphertext,
        innerIv = innerIv,
        envelopeCiphertext = envelopeCiphertext,
        envelopeIv = envelopeIv,
        envelopeSalt = envelopeSalt
    )
