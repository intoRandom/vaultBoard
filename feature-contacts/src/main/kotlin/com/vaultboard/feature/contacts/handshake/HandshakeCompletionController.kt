// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/HandshakeCompletionController.kt

package com.vaultboard.feature.contacts.handshake

import com.vaultboard.corecrypto.Fingerprint
import com.vaultboard.corecrypto.KeyAgreement
import com.vaultboard.corecrypto.KeyEncapsulation
import com.vaultboard.corecrypto.RatchetInit
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.RatchetMode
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
    /**
     * [existingName]: nombre actual si ya es un contacto con este tipo; continuar renueva su sesión.
     * [otherContact]: la misma persona con otro tipo; continuar crea un contacto adicional.
     */
    class Usable(
            val mode: RatchetMode,
            val existingName: String?,
            val otherContact: ContactSummary?
    ) : ScannedCode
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

    /** La clave ML-KEM se crea con la primera invitación post-cuántica, y para eso hace falta la passphrase. */
    suspend fun invitationNeedsPassphrase(mode: RatchetMode, freshDbKeyForHigh: ByteArray? = null): Boolean =
            mode == RatchetMode.POST_QUANTUM &&
                    dataAccess.transaction(freshDbKeyForHigh) { identity.getKem() == null }

    /**
     * Invitación nueva: cada una abre una sesión con claves distintas. [passphrase] solo se usa si
     * [invitationNeedsPassphrase]; si no es correcta lanza AEADBadTagException.
     */
    suspend fun createInvitation(
            mode: RatchetMode,
            passphrase: String,
            freshDbKeyForHigh: ByteArray? = null
    ): QrPayload.Init = dataAccess.transaction(freshDbKeyForHigh) {
        val local = localIdentity()
        val kem = if (mode == RatchetMode.POST_QUANTUM) kemIdentity(local, passphrase) else null
        QrPayload.Init(publicKey = local.publicKey, nonce = newNonce(), kemPublicKey = kem?.publicKey)
    }

    suspend fun inspect(scanned: QrPayload, freshDbKeyForHigh: ByteArray? = null): ScannedCode =
            dataAccess.transaction(freshDbKeyForHigh) {
                val local = localIdentity()
                when {
                    scanned.publicKey.contentEquals(local.publicKey) -> ScannedCode.OwnCode
                    !scanned.isFor(local) -> ScannedCode.OtherRecipient
                    else -> {
                        val (sameType, otherType) = contacts.getAll()
                                .filter { it.publicKey.contentEquals(scanned.publicKey) }
                                .partition { it.ratchetMode == scanned.mode() }
                        ScannedCode.Usable(
                                mode = scanned.mode(),
                                existingName = sameType.firstOrNull()?.name,
                                otherContact = otherType.firstOrNull()?.summary()
                        )
                    }
                }
            }

    /**
     * Completa el contacto con un código que [inspect] dio por utilizable. Si ya existía (misma clave
     * pública y mismo tipo), renueva su sesión en vez de duplicarlo; con otro tipo es un contacto aparte,
     * así nadie puede bajar a otro a una protección menor con una invitación nueva. Repetir el mismo
     * código no cambia nada: la misma respuesta no reinicia las claves y la misma invitación devuelve la
     * misma respuesta.
     */
    suspend fun completeHandshake(
            contactName: String,
            scanned: QrPayload,
            passphrase: String,
            freshDbKeyForHigh: ByteArray? = null
    ): HandshakeResult = dataAccess.transaction(freshDbKeyForHigh) {
        val local = localIdentity()
        require(!scanned.publicKey.contentEquals(local.publicKey) && scanned.isFor(local)) { "Código no utilizable" }

        val (existing, others) = contacts.getAll().partition {
            it.publicKey.contentEquals(scanned.publicKey) && it.ratchetMode == scanned.mode()
        }
        if (others.any { it.name.equals(contactName, ignoreCase = true) }) {
            return@transaction HandshakeResult.NameTaken
        }
        val current = existing.firstOrNull()
        val currentSession = current?.let { ratchetStates.getByContactId(it.id) }

        val exchange = when (scanned) {
            is QrPayload.Init -> answer(scanned, local, passphrase, currentSession?.answered)
            is QrPayload.Response -> finish(scanned, local, passphrase)
        }
        val contactId = saveContact(current, contactName, scanned)
        val keys = exchange.keys
        val sameSession = keys == null || currentSession?.tagKeySend.contentEquals(keys.sendTagKey)
        if (!sameSession) {
            ratchetStates.save(
                    RatchetState(
                            contactId = contactId,
                            chainKeySend = keys.sendChainKey,
                            chainKeyReceive = keys.receiveChainKey,
                            tagKeySend = keys.sendTagKey,
                            tagKeyReceive = keys.receiveTagKey,
                            answered = exchange.response?.let {
                                AnsweredInvitation(it.initNonce, it.responseNonce, it.kem?.ciphertext)
                            }
                    )
            )
        }
        HandshakeResult.Completed(MainAppData(contacts = contacts.getAllSummaries()), exchange.response)
    }

    /** [keys]: null si la sesión actual ya es la de este código. */
    private class Exchange(val keys: RatchetInit.SessionKeys?, val response: QrPayload.Response?)

    /** Responde a una invitación; si es la de la sesión actual, con la misma respuesta. */
    private suspend fun SecureTransaction.answer(
            invitation: QrPayload.Init,
            local: StoredIdentity,
            passphrase: String,
            answered: AnsweredInvitation?
    ): Exchange {
        fun response(nonce: ByteArray, kem: QrPayload.KemReply?) = QrPayload.Response(
                publicKey = local.publicKey,
                recipient = Fingerprint.shortBytes(invitation.publicKey),
                initNonce = invitation.nonce,
                responseNonce = nonce,
                kem = kem
        )

        val previousNonce = answered?.responseNonceFor(invitation.nonce)
        val kemPublicKey = invitation.kemPublicKey
        if (kemPublicKey == null) {
            val response = response(previousNonce ?: newNonce(), kem = null)
            val keys = withSharedSecret(local, invitation.publicKey, passphrase) { secret ->
                RatchetInit.deriveSession(secret, local.publicKey, invitation.publicKey, response.sessionSalt)
            }
            return Exchange(keys, response)
        }

        val ownKeyHash = KeyEncapsulation.keyHash(kemIdentity(local, passphrase).publicKey)
        val previousCiphertext = answered?.kemCiphertext
        if (previousNonce != null && previousCiphertext != null) {
            return Exchange(keys = null, response(previousNonce, QrPayload.KemReply(ownKeyHash, previousCiphertext)))
        }
        val sent = KeyEncapsulation.encapsulate(kemPublicKey)
        try {
            val response = response(newNonce(), QrPayload.KemReply(ownKeyHash, sent.ciphertext))
            val keys = withSharedSecret(local, invitation.publicKey, passphrase) { secret ->
                RatchetInit.derivePostQuantumSession(
                        secret, sent.secret, kemPublicKey, sent.ciphertext,
                        local.publicKey, invitation.publicKey, response.sessionSalt
                )
            }
            return Exchange(keys, response)
        } finally {
            sent.secret.fill(0)
        }
    }

    /** Termina el intercambio con la respuesta a una invitación propia. */
    private suspend fun SecureTransaction.finish(
            response: QrPayload.Response,
            local: StoredIdentity,
            passphrase: String
    ): Exchange {
        val kemReply = response.kem
        val keys = if (kemReply == null) {
            withSharedSecret(local, response.publicKey, passphrase) { secret ->
                RatchetInit.deriveSession(secret, local.publicKey, response.publicKey, response.sessionSalt)
            }
        } else {
            val kem = identity.getKem() ?: error("No hay clave ML-KEM")
            val kemSecret = withPrivateKey(kem, passphrase) { KeyEncapsulation.decapsulate(it, kemReply.ciphertext) }
            try {
                withSharedSecret(local, response.publicKey, passphrase) { secret ->
                    RatchetInit.derivePostQuantumSession(
                            secret, kemSecret, kem.publicKey, kemReply.ciphertext,
                            local.publicKey, response.publicKey, response.sessionSalt
                    )
                }
            } finally {
                kemSecret.fill(0)
            }
        }
        return Exchange(keys, response = null)
    }

    private fun QrPayload.mode(): RatchetMode =
            RatchetMode.fromCode(ratchetMode.toInt()) ?: error("Tipo de encriptación desconocido: $ratchetMode")

    /** Resumen de la clave ML-KEM de quien hizo el código. */
    private fun QrPayload.kemKeyHash(): ByteArray? = when (this) {
        is QrPayload.Init -> kemPublicKey?.let(KeyEncapsulation::keyHash)
        is QrPayload.Response -> kem?.keyHash
    }

    /** Una invitación sirve para cualquiera; una respuesta, solo para quien invitó. */
    private fun QrPayload.isFor(local: StoredIdentity): Boolean =
            this !is QrPayload.Response || recipient.contentEquals(Fingerprint.shortBytes(local.publicKey))

    private suspend fun SecureTransaction.localIdentity(): StoredIdentity =
            identity.get() ?: error("No identity found")

    /** Par ML-KEM propio; se crea la primera vez, con la misma protección que la identidad. */
    private suspend fun SecureTransaction.kemIdentity(local: StoredIdentity, passphrase: String): StoredIdentity {
        identity.getKem()?.let { return it }
        // Comprueba la passphrase: con una equivocada, la clave nueva quedaría inaccesible.
        envelopeCipher.unwrap(local.envelope(), passphrase)

        val keys = KeyEncapsulation.generateKeyPair()
        try {
            val inner = identityKeyProvider.wrap(keys.privateKey)
            val envelope = envelopeCipher.wrap(inner, passphrase)
            return StoredIdentity(
                    keys.publicKey, inner.ciphertext, inner.iv, envelope.ciphertext, envelope.iv, envelope.salt
            ).also { identity.saveKem(it) }
        } finally {
            keys.privateKey.fill(0)
        }
    }

    private suspend fun SecureTransaction.saveContact(existing: Contact?, name: String, scanned: QrPayload): Long {
        val kemKeyHash = scanned.kemKeyHash()
        val contact = Contact(
                id = existing?.id ?: 0,
                name = name,
                publicKey = scanned.publicKey,
                fingerprint = Fingerprint.of(scanned.publicKey),
                ratchetMode = scanned.mode(),
                // Mismas claves públicas: lo que se verificó sigue siendo válido.
                verified = existing != null && existing.verified && existing.kemKeyHash.contentEquals(kemKeyHash),
                kemKeyHash = kemKeyHash
        )
        if (existing == null) return contacts.insert(contact)
        contacts.update(contact)
        return contact.id
    }

    private fun StoredIdentity.envelope() = PassphraseEnvelope(envelopeCiphertext, envelopeIv, envelopeSalt)

    /** Clave privada en claro solo durante [block]. */
    private suspend fun <T> withPrivateKey(stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T): T {
        val privateKey = identityKeyProvider.unwrap(envelopeCipher.unwrap(stored.envelope(), passphrase))
        try {
            return block(privateKey)
        } finally {
            privateKey.fill(0)
        }
    }

    private suspend fun <T> withSharedSecret(
            local: StoredIdentity,
            remotePublicKey: ByteArray,
            passphrase: String,
            block: (ByteArray) -> T
    ): T = withPrivateKey(local, passphrase) { privateKey ->
        val sharedSecret = KeyAgreement.deriveSharedSecret(privateKey, remotePublicKey)
        try {
            block(sharedSecret)
        } finally {
            sharedSecret.fill(0)
        }
    }

    private fun newNonce(): ByteArray = ByteArray(QrPayload.NONCE_SIZE).also { SecureRandom().nextBytes(it) }
}
