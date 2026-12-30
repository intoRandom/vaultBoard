// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityLevelStore.kt

package com.vaultboard.coresession.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corestorage.PassphraseEnvelope
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

private const val STORE_NAME = "security_level"
private val Context.securityLevelDataStore by preferencesDataStore(name = STORE_NAME)

/**
 * Persists the only things the app is allowed to know before unlocking the DB (doc: "the only
 * thing the app should know is level_app"):
 * - level_app: which login UI to show.
 * - the DB_KEY's PassphraseEnvelope: needed to even begin deriving DB_KEY (chicken-and-egg —
 *   it can't live inside the DB it unlocks). Base64-encoded, plain storage; the envelope's own
 *   AEAD is what protects it, not this store.
 * - the own key's new envelope, which the DB may not have saved yet: only while a security change
 *   lasts ([SecurityUpdate]).
 * - the consecutive incorrect passphrases ([PassphraseAttempts]).
 */
class SecurityLevelStore internal constructor(private val store: DataStore<Preferences>, private val directory: File) {

    constructor(context: Context) : this(
        context.securityLevelDataStore, checkNotNull(context.preferencesDataStoreFile(STORE_NAME).parentFile)
    )

    private val levelKey = intPreferencesKey("level_app")
    private val failedKey = intPreferencesKey("failed_passphrases")
    private val failedElapsedKey = longPreferencesKey("failed_passphrase_elapsed")
    private val dbEnvelope = EnvelopeKeys("db_envelope")
    private val pendingIdentityKeys = EnvelopeKeys("pending_identity_envelope")

    suspend fun readAppLevel(): SecurityLevel? =
        store.data.firstOrNull()?.get(levelKey)?.let(SecurityLevel.entries::getOrNull)

    suspend fun writeAppLevel(level: SecurityLevel) {
        store.edit { it[levelKey] = level.ordinal }
    }

    suspend fun readDbEnvelope(): PassphraseEnvelope? = store.data.firstOrNull()?.let(dbEnvelope::read)

    suspend fun writeDbEnvelope(envelope: PassphraseEnvelope) {
        store.edit { dbEnvelope.write(it, envelope) }
    }

    internal suspend fun readPassphraseAttempts(): PassphraseAttempts =
        store.data.firstOrNull()?.let(::attempts) ?: PassphraseAttempts(0, 0)

    /**
     * Counts the attempt before checking it, so that closing the app halfway does not hide it; if correct, it
     * is cleared with [clearPassphraseAttempts]. If still waiting, throws [TooManyAttemptsException].
     */
    internal suspend fun beginPassphraseAttempt(elapsed: Long) {
        store.edit {
            val previous = attempts(it)
            val wait = previous.waitMs(elapsed)
            if (wait > 0) throw TooManyAttemptsException(wait)
            it[failedKey] = previous.failed + 1
            it[failedElapsedKey] = elapsed
        }
    }

    internal suspend fun clearPassphraseAttempts() {
        store.edit {
            it.remove(failedKey)
            it.remove(failedElapsedKey)
        }
    }

    private fun attempts(prefs: Preferences) =
        PassphraseAttempts(prefs[failedKey] ?: 0, prefs[failedElapsedKey] ?: 0)

    /** All in a single write: either it is complete or nothing remains. */
    internal suspend fun writeSecurity(level: SecurityLevel, envelope: PassphraseEnvelope, pendingIdentity: PassphraseEnvelope?) {
        store.edit {
            it[levelKey] = level.ordinal
            dbEnvelope.write(it, envelope)
            pendingIdentityKeys.write(it, pendingIdentity)
        }
        flushDirectory()
    }

    internal suspend fun readPendingIdentity(): PassphraseEnvelope? =
        store.data.firstOrNull()?.let(pendingIdentityKeys::read)

    internal suspend fun clearPendingIdentity() {
        store.edit { pendingIdentityKeys.write(it, null) }
    }

    /**
     * DataStore replaces the file without making the rename durable: if the phone lost power, the DB
     * could keep a change that was lost here.
     */
    private suspend fun flushDirectory() = withContext(Dispatchers.IO) {
        try {
            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (e: IOException) {
            // The file system does not support it: the file is already written anyway.
        }
    }
}

private class EnvelopeKeys(name: String) {
    private val ciphertext = stringPreferencesKey("${name}_ciphertext")
    private val iv = stringPreferencesKey("${name}_iv")
    private val salt = stringPreferencesKey("${name}_salt")
    private val emptyKey = stringPreferencesKey("${name}_empty_passphrase_key")

    fun read(prefs: Preferences): PassphraseEnvelope? {
        fun bytes(key: Preferences.Key<String>) = prefs[key]?.let(Base64.getDecoder()::decode)
        return PassphraseEnvelope(
            ciphertext = bytes(ciphertext) ?: return null,
            iv = bytes(iv) ?: return null,
            salt = bytes(salt) ?: return null,
            emptyPassphraseKey = bytes(emptyKey)
        )
    }

    /** null deletes it. When moving to Medium/High, Low's precomputed key is discarded. */
    fun write(prefs: MutablePreferences, envelope: PassphraseEnvelope?) {
        fun put(key: Preferences.Key<String>, value: ByteArray?) {
            if (value == null) prefs.remove(key) else prefs[key] = Base64.getEncoder().encodeToString(value)
        }
        put(ciphertext, envelope?.ciphertext)
        put(iv, envelope?.iv)
        put(salt, envelope?.salt)
        put(emptyKey, envelope?.emptyPassphraseKey)
    }
}
