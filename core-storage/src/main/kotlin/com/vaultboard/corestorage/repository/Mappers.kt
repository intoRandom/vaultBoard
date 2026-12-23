// core-storage/src/main/kotlin/com/vaultboard/corestorage/repository/Mappers.kt

package com.vaultboard.corestorage.repository

import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SkippedKey
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.model.StoredFile
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.coredomain.model.VaultItem
import com.vaultboard.coredomain.model.VaultItemSummary
import com.vaultboard.coredomain.model.VaultSender
import com.vaultboard.coredomain.model.VaultText
import com.vaultboard.corestorage.dao.ContactSummaryRow
import com.vaultboard.corestorage.dao.VaultItemRow
import com.vaultboard.corestorage.dao.VaultItemSummaryRow
import com.vaultboard.corestorage.entities.ContactEntity
import com.vaultboard.corestorage.entities.IdentityEntity
import com.vaultboard.corestorage.entities.RatchetStateEntity
import com.vaultboard.corestorage.entities.SkippedKeyEntity
import com.vaultboard.corestorage.entities.VaultItemEntity

private fun ratchetModeOf(code: Int): RatchetMode =
    RatchetMode.fromCode(code) ?: error("ratchetMode desconocido en DB: $code")

internal fun ContactEntity.toDomain() =
    Contact(
        id = id, name = name, publicKey = publicKey, fingerprint = fingerprint,
        ratchetMode = ratchetModeOf(ratchetMode), verified = verified, kemKeyHash = kemKeyHash
    )

internal fun Contact.toEntity() =
    ContactEntity(
        id = id, name = name, publicKey = publicKey, fingerprint = fingerprint,
        ratchetMode = ratchetMode.code, verified = verified, kemKeyHash = kemKeyHash
    )

internal fun ContactSummaryRow.toDomain() =
    ContactSummary(id = id, name = name, ratchetMode = ratchetModeOf(ratchetMode), verified = verified)

internal fun RatchetStateEntity.toDomain(skippedKeys: List<SkippedKeyEntity>) =
    RatchetState(
        contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive,
        skippedKeys.map { SkippedKey(it.position, it.messageKey) },
        answered = answeredInitNonce?.let { init -> answeredResponseNonce?.let { AnsweredInvitation(init, it, answeredKemCiphertext) } }
    )

internal fun RatchetState.toEntity() =
    RatchetStateEntity(
        contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive,
        answered?.initNonce, answered?.responseNonce, answered?.kemCiphertext
    )

internal fun VaultItemSummaryRow.toDomain() =
    VaultItemSummary(id, VaultSender(contactId, senderName), savedAt, title, size)

internal fun VaultItemRow.toDomain(): VaultItem = with(item) {
    val sender = VaultSender(contactId, senderName)
    when (type) {
        VaultItemEntity.TYPE_TEXT -> VaultText(id, sender, savedAt, text!!)
        VaultItemEntity.TYPE_FILE ->
            VaultFile(id, sender, savedAt, StoredFile(fileName!!, mimeType!!, size!!, storedName!!, fileKey!!))
        else -> error("Tipo de elemento desconocido en DB: $type")
    }
}

internal fun IdentityEntity.toDomain() =
    StoredIdentity(publicKey, innerCiphertext, innerIv, envelopeCiphertext, envelopeIv, envelopeSalt)

internal fun StoredIdentity.toEntity(rowId: Int) =
    IdentityEntity(
        id = rowId,
        publicKey = publicKey,
        innerCiphertext = innerCiphertext,
        innerIv = innerIv,
        envelopeCiphertext = envelopeCiphertext,
        envelopeIv = envelopeIv,
        envelopeSalt = envelopeSalt
    )
