// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/QrHandshake.kt

package com.vaultboard.feature.contacts.handshake

import com.vaultboard.corecrypto.Fingerprint
import com.vaultboard.corecrypto.IdentityGenerator
import com.vaultboard.corecrypto.KeyEncapsulation
import com.vaultboard.corecrypto.QrKeyExchange
import com.vaultboard.corecrypto.RatchetInit
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.InvitationPeriod
import com.vaultboard.coredomain.model.InvitationValidity
import com.vaultboard.coredomain.model.PendingInvitation
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.model.renew
import com.vaultboard.coreformat.QrPayload

sealed interface HandshakeResult {
    /**
     * [response] is the QR the contact must scan; null if the scanned one was already a response. [renewing]:
     * the previous session is kept until a message arrives with the new one.
     */
    class Completed(val response: QrPayload.Response?, val renewing: Boolean) : HandshakeResult

    /** A different contact already uses that name. */
    data object NameTaken : HandshakeResult

    /** Nothing was saved. */
    class Rejected(val reason: CodeRejection) : HandshakeResult
}

/** What a scanned code is, before asking for more data. */
sealed interface ScannedCode {
    /**
     * [existingName]: current name if it is already a contact with this type; continuing renews its session.
     * [otherContact]: the same person with another type; continuing creates an additional contact.
     */
    class Usable(
        val mode: RatchetMode,
        val existingName: String?,
        val otherContact: ContactSummary?
    ) : ScannedCode

    class Rejected(val reason: CodeRejection) : ScannedCode
}

enum class CodeRejection {
    OWN_CODE,
    EXPIRED,

    /** The date is in the future: the clock of one of the two phones is wrong. */
    CLOCK_MISMATCH,

    /** Response to an invitation already used, cancelled, or expired and deleted, or from another person. */
    NOT_PENDING,

    /** Someone changed the invitation or the response on the way, or the code is damaged. */
    ALTERED
}

/** The identity's private key, in the clear only during the block. */
internal interface IdentityKeyAccess {
    suspend fun <T> withPrivateKey(stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T): T
}

/**
 * Rules of the QR exchange (definitions.md §8) over an already open transaction. No Android and no
 * Keystore, so that both people can be tested in the same test.
 */
internal class QrHandshake(
    private val identityKey: IdentityKeyAccess,
    private val now: () -> Long = System::currentTimeMillis
) {

    /** New invitation for a single person. */
    suspend fun invite(
        transaction: SecureTransaction, mode: RatchetMode, validity: InvitationValidity
    ): QrPayload.Init = with(transaction) {
        invitations.deleteExpired(now())
        val ephemeral = IdentityGenerator.generateIdentity()
        val kem = if (mode == RatchetMode.POST_QUANTUM) KeyEncapsulation.generateKeyPair() else null
        try {
            val payload = QrPayload.Init(
                publicKey = localIdentity().publicKey,
                ephemeralKey = ephemeral.publicKey,
                createdAt = now() / SECOND,
                validitySeconds = validity.millis / SECOND,
                kemPublicKey = kem?.publicKey
            )
            val bytes = QrPayload.encode(payload)
            invitations.insert(
                PendingInvitation(
                    code = QrKeyExchange.invitationId(bytes),
                    ratchetMode = mode,
                    period = payload.period(),
                    payload = bytes,
                    ephemeralPrivateKey = ephemeral.privateKey,
                    kemPrivateKey = kem?.privateKey
                )
            )
            payload
        } finally {
            ephemeral.privateKey.fill(0)
            kem?.privateKey?.fill(0)
        }
    }

    suspend fun inspect(transaction: SecureTransaction, scanned: QrPayload): ScannedCode = with(transaction) {
        rejection(scanned)?.let { return ScannedCode.Rejected(it) }
        val (sameType, otherType) = contacts.getAll()
            .filter { it.publicKey.contentEquals(scanned.publicKey) }
            .partition { it.ratchetMode == scanned.mode() }
        ScannedCode.Usable(
            mode = scanned.mode(),
            existingName = sameType.firstOrNull()?.name,
            otherContact = otherType.firstOrNull()?.summary()
        )
    }

    /**
     * Completes the contact. If it already existed (same public key and same type), it renews its session
     * instead of duplicating it; with another type it is a separate contact. An own invitation is deleted with
     * the first valid response; an altered one does not consume it, so that a fake code cannot void the real one.
     */
    suspend fun complete(
        transaction: SecureTransaction, contactName: String, scanned: QrPayload, passphrase: String
    ): HandshakeResult = with(transaction) {
        rejection(scanned)?.let { return HandshakeResult.Rejected(it) } // it may have expired while the name was being typed

        val (existing, others) = contacts.getAll().partition {
            it.publicKey.contentEquals(scanned.publicKey) && it.ratchetMode == scanned.mode()
        }
        if (others.any { it.name.equals(contactName, ignoreCase = true) }) return HandshakeResult.NameTaken
        val current = existing.firstOrNull()

        when (scanned) {
            is QrPayload.Init -> {
                val code = QrKeyExchange.invitationId(QrPayload.encode(scanned))
                // The same invitation, in full, returns the same response: in case it was lost before being sent.
                val previous = current?.let { ratchetStates.getByContactId(it.id) }?.responseTo(code)
                if (previous != null) {
                    return completed(
                        saveContact(current, contactName, scanned), QrPayload.decode(previous) as QrPayload.Response
                    )
                }
                val answer = answer(scanned, code, passphrase) ?: return HandshakeResult.Rejected(CodeRejection.ALTERED)
                val contactId = saveContact(current, contactName, scanned)
                saveSession(contactId, answer.keys, AnsweredInvitation(code, QrPayload.encode(answer.response)))
                completed(contactId, answer.response)
            }

            is QrPayload.Response -> {
                val invitation = checkNotNull(invitations.getByCode(scanned.invitationId))
                val keys = finish(invitation, scanned, passphrase)
                    ?: return HandshakeResult.Rejected(CodeRejection.ALTERED)
                val contactId = saveContact(current, contactName, scanned)
                saveSession(contactId, keys, answered = null)
                invitations.deleteById(invitation.id)
                completed(contactId, response = null)
            }
        }
    }

    private suspend fun SecureTransaction.completed(contactId: Long, response: QrPayload.Response?) =
        HandshakeResult.Completed(response, checkNotNull(ratchetStates.getByContactId(contactId)).renewing)

    /** What can be known without using the private key. null: it is possible to continue. */
    private suspend fun SecureTransaction.rejection(scanned: QrPayload): CodeRejection? {
        if (scanned.publicKey.contentEquals(localIdentity().publicKey)) return CodeRejection.OWN_CODE
        val status = when (scanned) {
            // Early warning: the inviter is the one who decides, with the date they stored.
            is QrPayload.Init -> scanned.period().statusAt(now(), InvitationPeriod.CLOCK_TOLERANCE)
            is QrPayload.Response -> {
                val invitation = invitations.getByCode(scanned.invitationId) ?: return CodeRejection.NOT_PENDING
                if (invitation.ratchetMode != scanned.mode()) return CodeRejection.ALTERED
                invitation.period.statusAt(now())
            }
        }
        return when (status) {
            InvitationPeriod.Status.VALID -> null
            InvitationPeriod.Status.EXPIRED -> CodeRejection.EXPIRED
            InvitationPeriod.Status.CLOCK_MISMATCH -> CodeRejection.CLOCK_MISMATCH
        }
    }

    private class Answer(val keys: RatchetInit.SessionKeys, val response: QrPayload.Response)

    /** null if the invitation carries unusable keys. */
    private suspend fun SecureTransaction.answer(
        invitation: QrPayload.Init, code: ByteArray, passphrase: String
    ): Answer? {
        val local = localIdentity()
        val ephemeral = IdentityGenerator.generateIdentity()
        val kem = invitation.kemPublicKey?.let { key -> orNullIfUnusable { KeyEncapsulation.encapsulate(key) } ?: return null }
        try {
            fun response(seal: ByteArray) =
                QrPayload.Response(local.publicKey, code, ephemeral.publicKey, kem?.ciphertext, seal)

            val unsealed = QrPayload.encodeUnsealed(response(seal = ByteArray(QrPayload.SEAL_SIZE)))
            val result = identityKey.withPrivateKey(local, passphrase) { privateKey ->
                orNullIfUnusable {
                    QrKeyExchange.asResponder(
                        QrKeyExchange.LocalKeys(privateKey, ephemeral.privateKey), local.publicKey,
                        QrKeyExchange.RemoteKeys(invitation.publicKey, invitation.ephemeralKey),
                        kem?.secret, QrPayload.encode(invitation), unsealed
                    )
                }
            } ?: return null
            return Answer(result.session, response(result.seal))
        } finally {
            ephemeral.privateKey.fill(0)
            kem?.secret?.fill(0)
        }
    }

    /** null if the seal does not correspond to the stored invitation and this response. */
    private suspend fun SecureTransaction.finish(
        invitation: PendingInvitation, response: QrPayload.Response, passphrase: String
    ): RatchetInit.SessionKeys? {
        val local = localIdentity()
        val kemSecret = response.kemCiphertext?.let {
            KeyEncapsulation.decapsulate(checkNotNull(invitation.kemPrivateKey), it)
        }
        try {
            val result = identityKey.withPrivateKey(local, passphrase) { privateKey ->
                orNullIfUnusable {
                    QrKeyExchange.asInviter(
                        QrKeyExchange.LocalKeys(privateKey, invitation.ephemeralPrivateKey), local.publicKey,
                        QrKeyExchange.RemoteKeys(response.publicKey, response.ephemeralKey),
                        kemSecret, invitation.payload, QrPayload.encodeUnsealed(response)
                    )
                }
            }
            return result?.takeIf { QrKeyExchange.isSameSeal(it.seal, response.seal) }?.session
        } finally {
            kemSecret?.fill(0)
            invitation.ephemeralPrivateKey.fill(0)
            invitation.kemPrivateKey?.fill(0)
        }
    }

    /** An invalid public key in someone else's code is not a failure of the app. */
    private inline fun <T> orNullIfUnusable(block: () -> T): T? = try {
        block()
    } catch (e: IllegalStateException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private suspend fun SecureTransaction.localIdentity(): StoredIdentity =
        identity.get() ?: error("No identity found")

    private suspend fun SecureTransaction.saveContact(existing: Contact?, name: String, scanned: QrPayload): Long {
        if (existing != null) {
            contacts.rename(existing.id, name) // same public key: the verification is still valid
            return existing.id
        }
        return contacts.insert(
            Contact(
                name = name,
                publicKey = scanned.publicKey,
                fingerprint = Fingerprint.of(scanned.publicKey),
                ratchetMode = scanned.mode()
            )
        )
    }

    private suspend fun SecureTransaction.saveSession(
        contactId: Long, keys: RatchetInit.SessionKeys, answered: AnsweredInvitation?
    ) = ratchetStates.renew(
        RatchetState(
            contactId = contactId,
            chainKeySend = keys.sendChainKey,
            chainKeyReceive = keys.receiveChainKey,
            tagKeySend = keys.sendTagKey,
            tagKeyReceive = keys.receiveTagKey,
            answered = answered
        )
    )

    private fun QrPayload.mode(): RatchetMode =
        RatchetMode.fromCode(ratchetMode.toInt()) ?: error("Unknown encryption type: $ratchetMode")
}

private const val SECOND = 1_000L

internal fun QrPayload.Init.period() =
    InvitationPeriod(createdAt * SECOND, (createdAt + validitySeconds) * SECOND)
