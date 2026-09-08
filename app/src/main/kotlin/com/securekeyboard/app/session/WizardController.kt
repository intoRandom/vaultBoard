// app/src/main/kotlin/com/securekeyboard/app/session/WizardController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corecrypto.IdentityGenerator
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.IdentityKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.corestorage.SecureDatabase
import com.securekeyboard.corestorage.entities.AppSettingsEntity
import com.securekeyboard.corestorage.entities.IdentityEntity
import javax.crypto.Cipher

class WizardController(
        private val context: Context,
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
        dbKeyProvider.ensureWrappingKeyExists()

        val (rawDbKey, dbKeyWrapped) = dbKeyProvider.generateAndWrap(dbKeyEncryptCipher)
        val dbEnvelope = envelopeCipher.wrap(dbKeyWrapped, passphrase)

        val database = SecureDatabase.open(context, rawDbKey)

        try {
            identityKeyProvider.ensureWrappingKeyExists()
            val identity = IdentityGenerator.generateIdentity()

            val identityWrapped = identityKeyProvider.wrap(identity.privateKey)
            val identityEnvelope = envelopeCipher.wrap(identityWrapped, passphrase)

            database.identityDao()
                    .insert(
                            IdentityEntity(
                                    publicKey = identity.publicKey,
                                    innerCiphertext = identityWrapped.ciphertext,
                                    innerIv = identityWrapped.iv,
                                    envelopeCiphertext = identityEnvelope.ciphertext,
                                    envelopeIv = identityEnvelope.iv,
                                    envelopeSalt = identityEnvelope.salt
                            )
                    )

            database.appSettingsDao().insert(AppSettingsEntity(securityLevel = level.ordinal))

            identity.privateKey.fill(0)

            levelStore.writeDbEnvelope(dbEnvelope)
            levelStore.writeAppLevel(level)
        } finally {
            database.close()
        }

        return if (level == SecurityLevel.HIGH) {
            rawDbKey.fill(0)
            null
        } else {
            rawDbKey
        }
    }
}