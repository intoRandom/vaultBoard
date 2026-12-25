// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/HandshakeCompletionController.kt

package com.vaultboard.feature.contacts.handshake

import com.vaultboard.coredomain.model.InvitationValidity
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.coresession.auth.OwnKeyProtection
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess

/**
 * Une las reglas del intercambio ([QrHandshake]) con la DB y la clave privada protegida. Never touches
 * biometrics directly — the caller (CreateQrScreen / ScanQrScreen) already ran the critical-action gate
 * and hands over a DB_KEY access path plus the passphrase for the identity envelope.
 */
class HandshakeCompletionController(
    private val dataAccess: SecureDataAccess,
    private val mainDataController: MainDataController,
    ownKeys: OwnKeyProtection = OwnKeyProtection()
) {

    private val handshake = QrHandshake(object : IdentityKeyAccess {
        override suspend fun <T> withPrivateKey(
            stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T
        ): T = ownKeys.withPrivateKey(stored, passphrase, block)
    })

    suspend fun createInvitation(
        mode: RatchetMode, validity: InvitationValidity, freshDbKeyForHigh: ByteArray? = null
    ): QrPayload.Init = dataAccess.transaction(freshDbKeyForHigh) {
        handshake.invite(this, mode, validity).also { mainDataController.refresh(this) }
    }

    /** El QR de una invitación pendiente, para mostrarlo otra vez. null si ya no existe. */
    suspend fun pendingInvitation(invitationId: Long, freshDbKeyForHigh: ByteArray? = null): QrPayload.Init? =
        dataAccess.transaction(freshDbKeyForHigh) {
            invitations.getById(invitationId)?.let { QrPayload.decode(it.payload) as QrPayload.Init }
        }

    suspend fun inspect(scanned: QrPayload, freshDbKeyForHigh: ByteArray? = null): ScannedCode =
        dataAccess.transaction(freshDbKeyForHigh) { handshake.inspect(this, scanned) }

    suspend fun completeHandshake(
        contactName: String,
        scanned: QrPayload,
        passphrase: String,
        freshDbKeyForHigh: ByteArray? = null
    ): HandshakeResult = dataAccess.transaction(freshDbKeyForHigh) {
        handshake.complete(this, contactName, scanned, passphrase).also { mainDataController.refresh(this) }
    }
}
