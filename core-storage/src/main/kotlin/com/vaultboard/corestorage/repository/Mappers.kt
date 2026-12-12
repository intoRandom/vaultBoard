// core-storage/src/main/kotlin/com/vaultboard/corestorage/repository/Mappers.kt

package com.vaultboard.corestorage.repository

import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corestorage.dao.ContactSummaryRow
import com.vaultboard.corestorage.entities.ContactEntity
import com.vaultboard.corestorage.entities.IdentityEntity
import com.vaultboard.corestorage.entities.RatchetStateEntity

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
