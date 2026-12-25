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
 * Persists the only things the app is allowed to know before unlocking the DB (doc: "lo unico
 * que deberia saber la app es el level_app"):
 * - level_app: which login UI to show.
 * - the DB_KEY's PassphraseEnvelope: needed to even begin deriving DB_KEY (chicken-and-egg —
 *   it can't live inside the DB it unlocks). Base64-encoded, plain storage; the envelope's own
 *   AEAD is what protects it, not this store.
 * - el sobre nuevo de la clave propia, que la DB quizá no llegó a guardar: solo mientras dura un cambio
 *   de seguridad ([SecurityUpdate]).
 * - las passphrases incorrectas seguidas ([PassphraseAttempts]).
 */
class SecurityLevelStore internal constructor(private val store: DataStore<Preferences>, private val directory: File) {

    constructor(context: Context) : this(
        context.securityLevelDataStore, checkNotNull(context.preferencesDataStoreFile(STORE_NAME).parentFile)
    )

    private val levelKey = intPreferencesKey("level_app")
    private val failedKey = intPreferencesKey("failed_passphrases")
    private val failedBootKey = intPreferencesKey("failed_passphrase_boot")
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
        store.data.firstOrNull()?.let(::attempts) ?: PassphraseAttempts(0, BootClock(0, 0))

    /**
     * Cuenta el intento antes de comprobarlo, para que cerrar la app a mitad no lo oculte; si acierta, se
     * borra con [clearPassphraseAttempts]. Si aún toca esperar, lanza [TooManyAttemptsException].
     */
    internal suspend fun beginPassphraseAttempt(now: BootClock) {
        store.edit {
            val previous = attempts(it)
            val wait = previous.waitMs(now)
            if (wait > 0) throw TooManyAttemptsException(wait)
            it[failedKey] = previous.failed + 1
            it[failedBootKey] = now.boot
            it[failedElapsedKey] = now.elapsed
        }
    }

    internal suspend fun clearPassphraseAttempts() {
        store.edit {
            it.remove(failedKey)
            it.remove(failedBootKey)
            it.remove(failedElapsedKey)
        }
    }

    private fun attempts(prefs: Preferences) =
        PassphraseAttempts(prefs[failedKey] ?: 0, BootClock(prefs[failedBootKey] ?: 0, prefs[failedElapsedKey] ?: 0))

    /** Todo en una sola escritura: o queda completo o no queda nada. */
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
     * DataStore reemplaza el archivo sin asegurar el cambio de nombre: si el teléfono se apagara, la DB
     * podría conservar un cambio que aquí se perdió.
     */
    private suspend fun flushDirectory() = withContext(Dispatchers.IO) {
        try {
            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (e: IOException) {
            // El sistema de archivos no lo admite: el archivo ya está escrito igualmente.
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

    /** null lo borra. Al pasar a Medium/High se descarta la clave precalculada de Low. */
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
