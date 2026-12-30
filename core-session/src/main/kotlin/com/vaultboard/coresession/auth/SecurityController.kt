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
 * Creates the app's protection (wizard) and changes it (Settings). Neither is cancelled halfway:
 * the DB_KEY and the own key must always end up with the same passphrase.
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
     * Always returns the DB_KEY in the clear: the caller needs it for the first load (in High it is not
     * cached in SessionVault) and is responsible for adopting or zeroizing it.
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
     * Changes the level, the passphrase or both. The DB_KEY and the own key don't change, only their
     * passphrase layer. If interrupted, nothing changes or it is completed when unlocking. It ends by
     * invalidating the session: the new scheme is first used at the next login.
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
            // Once decided, the new passphrase is the valid one: the next unlock completes whatever is missing.
            if (!decided) throw e
        } finally {
            rawDbKey.fill(0)
        }
        sessionVault.invalidate(LockReason.SECURITY_CHANGED)
    }
}
