// feature-onboarding/src/main/kotlin/com/securekeyboard/feature/onboarding/WizardController.kt

package com.securekeyboard.feature.onboarding

import com.securekeyboard.coresession.auth.SecurityLevelStore
import com.securekeyboard.coresession.data.SecureDataAccess

import com.securekeyboard.coredomain.model.SecurityLevel

import android.content.Context
import com.securekeyboard.corecrypto.IdentityGenerator
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.IdentityKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.coredomain.model.StoredIdentity
import javax.crypto.Cipher

class WizardController(
        private val context: Context,
        private val dataAccess: SecureDataAccess,
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher(),
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context)
) {

    suspend fun completeSetup(
            dbKeyEncryptCipher: Cipher,
            passphrase: String,
            level: SecurityLevel
    ): ByteArray? {
        val (rawDbKey, dbKeyWrapped) = dbKeyProvider.generateAndWrap(dbKeyEncryptCipher)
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

        return if (level == SecurityLevel.HIGH) {
            rawDbKey.fill(0)
            null
        } else {
            rawDbKey
        }
    }
}