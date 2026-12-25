// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityUpdate.kt

package com.vaultboard.coresession.auth

import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.corestorage.PassphraseEnvelope

/**
 * Cambia la passphrase en los dos sitios donde se usa: el sobre de DB_KEY ([SecurityLevelStore]) y los de
 * las claves propias (DB). No pueden escribirse a la vez, y quedarse a medias dejaría las claves privadas
 * inaccesibles. Por eso el primero guarda también una copia de los nuevos sobres de la DB: esa escritura
 * decide el cambio. Antes de ella no hay nada hecho; después, [finishPending] lo completa al desbloquear.
 */
internal class SecurityUpdate(private val levelStore: SecurityLevelStore, private val ownKeys: OwnKeyProtection) {

    /** Dentro de una transacción. Tras confirmarse, el caller llama a [SecurityLevelStore.clearPendingOwnKeys]. */
    suspend fun apply(
        transaction: SecureTransaction,
        newDbEnvelope: PassphraseEnvelope,
        newLevel: SecurityLevel,
        currentPassphrase: String,
        newPassphrase: String
    ) = with(transaction) {
        finishPending(this)
        // Todas las claves propias: la que se quedara atrás no se podría abrir más.
        val newIdentity = ownKeys.rewrap(identity.get() ?: error("No identity found"), currentPassphrase, newPassphrase)
        val newKem = identity.getKem()?.let { ownKeys.rewrap(it, currentPassphrase, newPassphrase) }
        identity.save(newIdentity)
        newKem?.let { identity.saveKem(it) }
        settings.setSecurityLevel(newLevel)

        // Lo último: si algo de lo anterior falla, no cambia nada.
        levelStore.writeSecurity(newLevel, newDbEnvelope, PendingOwnKeys(newIdentity.envelope(), newKem?.envelope()))
    }

    /**
     * Completa en la DB un cambio interrumpido; repetirlo no cambia nada. Va antes de usar las claves o el
     * nivel de la DB. Devuelve si había algo pendiente: el caller lo borra tras confirmar la transacción.
     */
    suspend fun finishPending(transaction: SecureTransaction): Boolean = with(transaction) {
        val pending = levelStore.readPendingOwnKeys() ?: return false
        identity.get()?.let { identity.save(it.with(pending.identity)) }
        pending.kem?.let { envelope -> identity.getKem()?.let { identity.saveKem(it.with(envelope)) } }
        levelStore.readAppLevel()?.let { settings.setSecurityLevel(it) }
        true
    }

    private fun StoredIdentity.envelope() = PassphraseEnvelope(envelopeCiphertext, envelopeIv, envelopeSalt)

    private fun StoredIdentity.with(envelope: PassphraseEnvelope) =
        withEnvelope(envelope.ciphertext, envelope.iv, envelope.salt)
}
