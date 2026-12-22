// feature-onboarding/src/main/kotlin/com/vaultboard/feature/onboarding/WizardController.kt

package com.vaultboard.feature.onboarding

import android.content.Context
import com.vaultboard.corecrypto.IdentityGenerator
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coresession.auth.SecurityLevelStore
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.corestorage.IdentityKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.Cipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class WizardController(
        private val context: Context,
        private val dataAccess: SecureDataAccess,
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher(),
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context)
) {

    /**
     * Devuelve siempre la DB_KEY en claro: el caller la necesita para la primera carga (en High no
     * queda cacheada en SessionVault) y es responsable de adoptarla o zeroizarla. No se cancela a
     * medias: identidad y envelopes deben quedar guardados juntos.
     */
    suspend fun completeSetup(
            dbKeyEncryptCipher: Cipher,
            passphrase: String,
            level: SecurityLevel
    ): ByteArray = withContext(NonCancellable) {
        val (rawDbKey, dbKeyWrapped) =
                withContext(Dispatchers.Default) { dbKeyProvider.generateAndWrap(dbKeyEncryptCipher) }
        val dbEnvelope = envelopeCipher.wrap(dbKeyWrapped, passphrase)

        dataAccess.withRawKey(rawDbKey) {
            identityKeyProvider.ensureFreshWrappingKey()
            val identity = IdentityGenerator.generateIdentity()

            val identityWrapped = identityKeyProvider.wrap(identity.privateKey)
            val identityEnvelope = envelopeCipher.wrap(identityWrapped, passphrase)

            this.identity.save(
                    StoredIdentity(
                            publicKey = identity.publicKey,
                            innerCiphertext = identityWrapped.ciphertext,
                            innerIv = identityWrapped.iv,
                            envelopeCiphertext = identityEnvelope.ciphertext,
                            envelopeIv = identityEnvelope.iv,
                            envelopeSalt = identityEnvelope.salt
                    )
            )

            settings.setSecurityLevel(level)

            identity.privateKey.fill(0)

            levelStore.writeDbEnvelope(dbEnvelope)
            levelStore.writeAppLevel(level)
        }

        rawDbKey
    }
}