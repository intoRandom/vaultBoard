// core-session/src/main/kotlin/com/vaultboard/coresession/auth/SecurityLevelStore.kt

package com.vaultboard.coresession.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

/** Sobres nuevos de las claves propias que la DB quizá no llegó a guardar. [kem]: null si no hay clave ML-KEM. */
internal class PendingOwnKeys(val identity: PassphraseEnvelope, val kem: PassphraseEnvelope?)

/**
 * Persists the only things the app is allowed to know before unlocking the DB (doc: "lo unico
 * que deberia saber la app es el level_app"):
 * - level_app: which login UI to show.
 * - the DB_KEY's PassphraseEnvelope: needed to even begin deriving DB_KEY (chicken-and-egg —
 *   it can't live inside the DB it unlocks). Base64-encoded, plain storage; the envelope's own
 *   AEAD is what protects it, not this store.
 * - [PendingOwnKeys], solo mientras dura un cambio de seguridad ([SecurityUpdate]).
 */
class SecurityLevelStore internal constructor(private val store: DataStore<Preferences>, private val directory: File) {

    constructor(context: Context) : this(
        context.securityLevelDataStore, checkNotNull(context.preferencesDataStoreFile(STORE_NAME).parentFile)
    )

    private val levelKey = intPreferencesKey("level_app")
    private val dbEnvelope = EnvelopeKeys("db_envelope")
    private val pendingIdentity = EnvelopeKeys("pending_identity_envelope")
    private val pendingKem = EnvelopeKeys("pending_kem_envelope")

    suspend fun readAppLevel(): SecurityLevel? =
        store.data.firstOrNull()?.get(levelKey)?.let(SecurityLevel.entries::getOrNull)

    suspend fun writeAppLevel(level: SecurityLevel) {
        store.edit { it[levelKey] = level.ordinal }
    }

    suspend fun readDbEnvelope(): PassphraseEnvelope? = store.data.firstOrNull()?.let(dbEnvelope::read)

    suspend fun writeDbEnvelope(envelope: PassphraseEnvelope) {
        store.edit { dbEnvelope.write(it, envelope) }
    }

    /** Todo en una sola escritura: o queda completo o no queda nada. */
    internal suspend fun writeSecurity(level: SecurityLevel, envelope: PassphraseEnvelope, pending: PendingOwnKeys?) {
        store.edit {
            it[levelKey] = level.ordinal
            dbEnvelope.write(it, envelope)
            pendingIdentity.write(it, pending?.identity)
            pendingKem.write(it, pending?.kem)
        }
        flushDirectory()
    }

    internal suspend fun readPendingOwnKeys(): PendingOwnKeys? {
        val prefs = store.data.firstOrNull() ?: return null
        return PendingOwnKeys(pendingIdentity.read(prefs) ?: return null, pendingKem.read(prefs))
    }

    internal suspend fun clearPendingOwnKeys() {
        store.edit {
            pendingIdentity.write(it, null)
            pendingKem.write(it, null)
        }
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
