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
 * Privacy preferences. Outside the encrypted DB because the keyboard needs them without unlocking;
 * do not store anything sensitive here.
 */
class PrivacySettings(private val context: Context) {

    /** true: the keyboard always blocks screenshots, not only at sensitive moments. */
    val strictKeyboardCapture: Flow<Boolean> =
        context.privacyDataStore.data
            .map { it[STRICT_KEYBOARD_CAPTURE] ?: false }
            .catch { emit(true) } // if it cannot be read, block as a precaution

    suspend fun setStrictKeyboardCapture(enabled: Boolean) {
        context.privacyDataStore.edit { it[STRICT_KEYBOARD_CAPTURE] = enabled }
    }
}
