// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityController.kt

package com.vaultboard.coresession.auth

import com.vaultboard.corecrypto.IdentityGenerator
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.Cipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Crea la protección de la app (wizard) y la cambia (Settings). Ninguna de las dos se cancela a medias:
 * la DB_KEY y la clave propia deben quedar siempre con la misma passphrase.
 */
class SecurityController(
    private val sessionVault: SessionVault,
    private val dataAccess: SecureDataAccess,
    private val levelStore: SecurityLevelStore,
    private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
    private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher(),
    private val ownKeys: OwnKeyProtection = OwnKeyProtection()
) {

    private val update = SecurityUpdate(levelStore, ownKeys)

    /**
     * Devuelve siempre la DB_KEY en claro: el caller la necesita para la primera carga (en High no
     * queda cacheada en SessionVault) y es responsable de adoptarla o zeroizarla.
     */
    suspend fun setUp(encryptCipher: Cipher, passphrase: String, level: SecurityLevel): ByteArray =
        withContext(NonCancellable) {
            val (rawDbKey, wrappedDbKey) =
                withContext(Dispatchers.Default) { dbKeyProvider.generateAndWrap(encryptCipher) }
            val dbEnvelope = envelopeCipher.wrap(wrappedDbKey, passphrase)

            dataAccess.withRawKey(rawDbKey) {
                ownKeys.reset()
                val keys = IdentityGenerator.generateIdentity()
                try {
                    identity.save(ownKeys.protect(keys.publicKey, keys.privateKey, passphrase))
                } finally {
                    keys.privateKey.fill(0)
                }
                settings.setSecurityLevel(level)

                levelStore.writeSecurity(level, dbEnvelope, pendingIdentity = null)
            }
            rawDbKey
        }

    /**
     * Cambia el nivel, la passphrase o ambos. La DB_KEY y la clave propia no cambian, solo su capa de
     * passphrase. Si se interrumpe, no cambia nada o se completa al desbloquear. Termina invalidando la
     * sesión: el nuevo esquema se estrena en el siguiente login.
     */
    suspend fun change(
        authenticatedCipher: Cipher,
        currentInnerWrapped: WrappedKeyMaterial,
        currentPassphrase: String,
        newLevel: SecurityLevel,
        newPassphrase: String
    ) = withContext(NonCancellable) {
        val rawDbKey =
            withContext(Dispatchers.Default) { dbKeyProvider.unwrap(authenticatedCipher, currentInnerWrapped) }
        var decided = false
        try {
            val newDbEnvelope = envelopeCipher.wrap(currentInnerWrapped, newPassphrase)
            dataAccess.withRawKey(rawDbKey) {
                update.apply(this, newDbEnvelope, newLevel, currentPassphrase, newPassphrase)
                decided = true
            }
            levelStore.clearPendingIdentity()
        } catch (e: Exception) {
            // Ya decidido, la passphrase nueva es la válida: el siguiente desbloqueo completa lo que falte.
            if (!decided) throw e
        } finally {
            rawDbKey.fill(0)
        }
        sessionVault.invalidate(LockReason.SECURITY_CHANGED)
    }
}
