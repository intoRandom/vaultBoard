// core-session/src/main/kotlin/com/vaultboard/coresession/privacy/PrivacySettings.kt

package com.vaultboard.coresession.privacy

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.privacyDataStore by preferencesDataStore(name = "privacy")

private val STRICT_KEYBOARD_CAPTURE = booleanPreferencesKey("strict_keyboard_capture")

/**
 * Preferencias de privacidad. Fuera de la DB cifrada porque el teclado las necesita sin desbloquear;
 * no guardar aquí nada sensible.
 */
class PrivacySettings(private val context: Context) {

    /** true: el teclado bloquea capturas siempre, no solo en momentos sensibles. */
    val strictKeyboardCapture: Flow<Boolean> =
        context.privacyDataStore.data
            .map { it[STRICT_KEYBOARD_CAPTURE] ?: false }
            .catch { emit(true) } // si no se puede leer, se bloquea por precaución

    suspend fun setStrictKeyboardCapture(enabled: Boolean) {
        context.privacyDataStore.edit { it[STRICT_KEYBOARD_CAPTURE] = enabled }
    }
}
