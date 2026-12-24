// core-session/src/main/kotlin/com/vaultboard/coresession/vault/LockTimes.kt

package com.vaultboard.coresession.vault

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND

/** Tiempos antes de bloquear que el usuario puede cambiar. Lista cerrada: nunca hay "sin límite". */
enum class LockTime(internal val key: String, val options: List<Long>, val default: Long) {
    /** Main App o panel abiertos y sin uso. */
    INACTIVITY("inactivity", listOf(1 * MINUTE, 2 * MINUTE, 5 * MINUTE, 10 * MINUTE), 2 * MINUTE),
    /** Low y Medium: panel cerrado, sin salir de la misma app. */
    KEYBOARD_SESSION("keyboard_session", listOf(1 * MINUTE, 2 * MINUTE, 5 * MINUTE, 10 * MINUTE), 5 * MINUTE),
    /** Para elegir un archivo o una imagen. */
    PICKER("picker", listOf(30 * SECOND, 1 * MINUTE, 2 * MINUTE, 3 * MINUTE), 1 * MINUTE);

    internal fun validOrDefault(stored: Long?): Long = stored?.takeIf { it in options } ?: default
}

private val Context.lockTimesDataStore by preferencesDataStore(name = "lock_times")

/** Único sitio con esos tiempos (definitions.md §5.7). Sin cifrar: hacen falta al bloquear y no son secretos. */
class LockTimes(private val context: Context) {

    val current: StateFlow<Map<LockTime, Long>> = context.lockTimesDataStore.data
        .map { stored -> LockTime.entries.associateWith { it.validOrDefault(stored[longPreferencesKey(it.key)]) } }
        .catch { emit(DEFAULTS) }
        .stateIn(MainScope(), SharingStarted.Eagerly, DEFAULTS)

    fun valueOf(time: LockTime): Long = current.value.getValue(time)

    suspend fun save(values: Map<LockTime, Long>) {
        context.lockTimesDataStore.edit { stored ->
            values.forEach { (time, value) -> stored[longPreferencesKey(time.key)] = time.validOrDefault(value) }
        }
    }

    private companion object {
        val DEFAULTS = LockTime.entries.associateWith { it.default }
    }
}
