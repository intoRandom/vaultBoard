// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/HandshakeCompletionController.kt

package com.vaultboard.feature.contacts.handshake

import com.vaultboard.corecrypto.Fingerprint
import com.vaultboard.corecrypto.KeyAgreement
import com.vaultboard.corecrypto.RatchetInit
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.coresession.data.MainAppData
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.corestorage.IdentityKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import java.security.SecureRandom

sealed interface HandshakeResult {
    /** [response] es el QR que el contacto debe escanear; null si el escaneado ya era una respuesta. */
    class Completed(val mainData: MainAppData, val response: QrPayload.Response?) : HandshakeResult

    /** Otro contacto distinto ya usa ese nombre. */
    data object NameTaken : HandshakeResult
}

/** Qué es un código leído, antes de pedir más datos. */
sealed interface ScannedCode {
    /** [existingName]: nombre actual si ya es un contacto; continuar renueva su sesión. */
    class Usable(val existingName: String?) : ScannedCode
    data object OwnCode : ScannedCode

    /** Respuesta a la invitación de otra persona. */
    data object OtherRecipient : ScannedCode
}

/**
 * Orchestrates the handshake's DB-touching half: resolving the identity private key (transiently —
 * doc: never cached, unlike DB_KEY), deriving the session keys, and persisting the contact. Never
 * touches biometrics/BiometricGateActivity directly — the caller (CreateQrScreen / ScanQrScreen)
 * already ran the critical-action gate and hands over a resolved DB_KEY access path (via
 * SecureDataAccess.transaction) plus the passphrase needed for the identity envelope layer.
 */
class HandshakeCompletionController(
        private val dataAccess: SecureDataAccess,
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    /** Invitación nueva: cada una abre una sesión con claves distintas. */
    suspend fun createInvitation(freshDbKeyForHigh: ByteArray? = null): QrPayload.Init =
            dataAccess.transaction(freshDbKeyForHigh) {
                QrPayload.Init(publicKey = localIdentity().publicKey, nonce = newNonce())
            }

    suspend fun inspect(scanned: QrPayload, freshDbKeyForHigh: ByteArray? = null): ScannedCode =
            dataAccess.transaction(freshDbKeyForHigh) {
                val local = localIdentity()
                when {
                    scanned.publicKey.contentEquals(local.publicKey) -> ScannedCode.OwnCode
                    !scanned.isFor(local) -> ScannedCode.OtherRecipient
                    else -> ScannedCode.Usable(
                            contacts.getAll().firstOrNull { it.publicKey.contentEquals(scanned.publicKey) }?.name
                    )
                }
            }

    /**
     * Completa el contacto con un código que [inspect] dio por utilizable. Si ya existía (misma clave
     * pública), renueva su sesión en vez de duplicarlo. Repetir el mismo código no cambia nada: la
     * misma respuesta no reinicia las claves y la misma invitación devuelve la misma respuesta.
     */
    suspend fun completeHandshake(
            contactName: String,
            scanned: QrPayload,
            passphrase: String,
            freshDbKeyForHigh: ByteArray? = null
    ): HandshakeResult = dataAccess.transaction(freshDbKeyForHigh) {
        val local = localIdentity()
        require(!scanned.publicKey.contentEquals(local.publicKey) && scanned.isFor(local)) { "Código no utilizable" }

        val (existing, others) = contacts.getAll().partition { it.publicKey.contentEquals(scanned.publicKey) }
        if (others.any { it.name.equals(contactName, ignoreCase = true) }) {
            return@transaction HandshakeResult.NameTaken
        }
        val currentSession = existing.firstOrNull()?.let { ratchetStates.getByContactId(it.id) }

        val response = when (scanned) {
            is QrPayload.Init -> QrPayload.Response(
                    publicKey = local.publicKey,
                    recipient = Fingerprint.shortBytes(scanned.publicKey),
                    initNonce = scanned.nonce,
                    responseNonce = currentSession?.answered?.responseNonceFor(scanned.nonce) ?: newNonce()
            )
            is QrPayload.Response -> null
        }
        val sessionSalt = (response ?: scanned as QrPayload.Response).sessionSalt
        val keys = deriveSession(local, scanned.publicKey, sessionSalt, passphrase)

        val contactId = saveContact(existing.firstOrNull(), contactName, scanned.publicKey)
        val sameSession = currentSession?.tagKeySend.contentEquals(keys.sendTagKey)
        if (!sameSession) {
            ratchetStates.save(
                    RatchetState(
                            contactId = contactId,
                            chainKeySend = keys.sendChainKey,
                            chainKeyReceive = keys.receiveChainKey,
                            tagKeySend = keys.sendTagKey,
                            tagKeyReceive = keys.receiveTagKey,
                            answered = response?.let { AnsweredInvitation(it.initNonce, it.responseNonce) }
                    )
            )
        }
        HandshakeResult.Completed(MainAppData(contacts = contacts.getAllSummaries()), response)
    }

    /** Una invitación sirve para cualquiera; una respuesta, solo para quien invitó. */
    private fun QrPayload.isFor(local: StoredIdentity): Boolean =
            this !is QrPayload.Response || recipient.contentEquals(Fingerprint.shortBytes(local.publicKey))

    private suspend fun SecureTransaction.localIdentity(): StoredIdentity =
            identity.get() ?: error("No identity found")

    private suspend fun SecureTransaction.saveContact(existing: Contact?, name: String, publicKey: ByteArray): Long {
        val contact = Contact(
                id = existing?.id ?: 0,
                name = name,
                publicKey = publicKey,
                fingerprint = Fingerprint.of(publicKey),
                // Misma clave pública: lo que se verificó sigue siendo válido.
                verified = existing?.verified ?: false
        )
        if (existing == null) return contacts.insert(contact)
        contacts.update(contact)
        return contact.id
    }

    private suspend fun deriveSession(
            local: StoredIdentity,
            remotePublicKey: ByteArray,
            sessionSalt: ByteArray,
            passphrase: String
    ): RatchetInit.SessionKeys {
        val envelope = PassphraseEnvelope(local.envelopeCiphertext, local.envelopeIv, local.envelopeSalt)
        val privateKey = identityKeyProvider.unwrap(envelopeCipher.unwrap(envelope, passphrase))
        try {
            val sharedSecret = KeyAgreement.deriveSharedSecret(privateKey, remotePublicKey)
            try {
                return RatchetInit.deriveSession(sharedSecret, local.publicKey, remotePublicKey, sessionSalt)
            } finally {
                sharedSecret.fill(0)
            }
        } finally {
            privateKey.fill(0)
        }
    }

    private fun newNonce(): ByteArray = ByteArray(QrPayload.NONCE_SIZE).also { SecureRandom().nextBytes(it) }
}
