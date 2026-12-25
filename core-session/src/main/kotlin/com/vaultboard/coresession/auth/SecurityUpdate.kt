// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityUpdate.kt

package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corestorage.PassphraseEnvelope

/**
 * Cambia la passphrase en los dos sitios donde se usa: el sobre de DB_KEY ([SecurityLevelStore]) y el de
 * la clave propia (DB). No pueden escribirse a la vez, y quedarse a medias dejaría la clave privada
 * inaccesible. Por eso el primero guarda también una copia del nuevo sobre de la DB: esa escritura
 * decide el cambio. Antes de ella no hay nada hecho; después, [finishPending] lo completa al desbloquear.
 */
internal class SecurityUpdate(private val levelStore: SecurityLevelStore, private val ownKeys: OwnKeyProtection) {

    /** Dentro de una transacción. Tras confirmarse, el caller llama a [SecurityLevelStore.clearPendingIdentity]. */
    suspend fun apply(
        transaction: SecureTransaction,
        newDbEnvelope: PassphraseEnvelope,
        newLevel: SecurityLevel,
        currentPassphrase: String,
        newPassphrase: String
    ) = with(transaction) {
        finishPending(this)
        val newIdentity = ownKeys.rewrap(identity.get() ?: error("No identity found"), currentPassphrase, newPassphrase)
        identity.save(newIdentity)
        settings.setSecurityLevel(newLevel)

        // Lo último: si algo de lo anterior falla, no cambia nada.
        levelStore.writeSecurity(newLevel, newDbEnvelope, newIdentity.envelope())
    }

    /**
     * Completa en la DB un cambio interrumpido; repetirlo no cambia nada. Va antes de usar la clave o el
     * nivel de la DB. Devuelve si había algo pendiente: el caller lo borra tras confirmar la transacción.
     */
    suspend fun finishPending(transaction: SecureTransaction): Boolean = with(transaction) {
        val pending = levelStore.readPendingIdentity() ?: return false
        identity.get()?.let { identity.save(it.with(pending)) }
        levelStore.readAppLevel()?.let { settings.setSecurityLevel(it) }
        true
    }

    private fun StoredIdentity.envelope() = PassphraseEnvelope(envelopeCiphertext, envelopeIv, envelopeSalt)

    private fun StoredIdentity.with(envelope: PassphraseEnvelope) =
        withEnvelope(envelope.ciphertext, envelope.iv, envelope.salt)
}
