// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityLevelStore.kt

package com.vaultboard.coresession.auth

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corestorage.PassphraseEnvelope
import kotlinx.coroutines.flow.firstOrNull

/**
 * Persists the only two things the app is allowed to know before unlocking the DB (doc: "lo unico
 * que deberia saber la app es el level_app"):
 * - level_app: which login UI to show.
 * - the DB_KEY's PassphraseEnvelope: needed to even begin deriving DB_KEY (chicken-and-egg —
 * ```
 *     it can't live inside the DB it unlocks). Base64-encoded, plain storage; the envelope's own
 *     AEAD is what protects it, not this store.
 * ```
 */
private val Context.securityLevelDataStore by preferencesDataStore(name = "security_level")

class SecurityLevelStore(private val context: Context) {

    private val levelKey = intPreferencesKey("level_app")
    private val envelopeCiphertextKey = stringPreferencesKey("db_envelope_ciphertext")
    private val envelopeIvKey = stringPreferencesKey("db_envelope_iv")
    private val envelopeSaltKey = stringPreferencesKey("db_envelope_salt")
    private val envelopeEmptyKey = stringPreferencesKey("db_envelope_empty_passphrase_key")

    suspend fun readAppLevel(): SecurityLevel? {
        val stored = context.securityLevelDataStore.data.firstOrNull()?.get(levelKey) ?: return null
        return SecurityLevel.entries.getOrNull(stored)
    }

    suspend fun writeAppLevel(level: SecurityLevel) {
        context.securityLevelDataStore.edit { prefs -> prefs[levelKey] = level.ordinal }
    }

    suspend fun readDbEnvelope(): PassphraseEnvelope? {
        val prefs = context.securityLevelDataStore.data.firstOrNull() ?: return null
        val ciphertext = prefs[envelopeCiphertextKey] ?: return null
        val iv = prefs[envelopeIvKey] ?: return null
        val salt = prefs[envelopeSaltKey] ?: return null
        return PassphraseEnvelope(
                ciphertext = Base64.decode(ciphertext, Base64.NO_WRAP),
                iv = Base64.decode(iv, Base64.NO_WRAP),
                salt = Base64.decode(salt, Base64.NO_WRAP),
                emptyPassphraseKey = prefs[envelopeEmptyKey]?.let { Base64.decode(it, Base64.NO_WRAP) }
        )
    }

    suspend fun writeDbEnvelope(envelope: PassphraseEnvelope) {
        context.securityLevelDataStore.edit { prefs ->
            prefs[envelopeCiphertextKey] =
                    Base64.encodeToString(envelope.ciphertext, Base64.NO_WRAP)
            prefs[envelopeIvKey] = Base64.encodeToString(envelope.iv, Base64.NO_WRAP)
            prefs[envelopeSaltKey] = Base64.encodeToString(envelope.salt, Base64.NO_WRAP)
            // Al pasar a Medium/High se descarta la de Low.
            val emptyKey = envelope.emptyPassphraseKey
            if (emptyKey != null) prefs[envelopeEmptyKey] = Base64.encodeToString(emptyKey, Base64.NO_WRAP)
            else prefs.remove(envelopeEmptyKey)
        }
    }
}
