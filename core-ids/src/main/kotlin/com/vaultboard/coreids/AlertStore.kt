// core-ids/src/main/kotlin/com/vaultboard/coreids/AlertStore.kt

package com.vaultboard.coreids

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.alertsDataStore by preferencesDataStore(
    name = "alerts",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

private val ALERTS = stringSetPreferencesKey("alerts")

/**
 * Historial de alertas. Fuera de la DB cifrada porque se lee antes de desbloquear. Un fallo de disco
 * no impide entrar: nada se considera silenciado y la alerta se muestra.
 */
internal class AlertStore(private val context: Context) {

    val log: Flow<List<Alert>> = context.alertsDataStore.data
        .map { it[ALERTS].orEmpty().mapNotNull(AlertLog::decode).sortedByDescending(Alert::lastSeen) }
        .catch { emit(emptyList()) }

    suspend fun update(transform: (List<Alert>) -> List<Alert>) {
        try {
            context.alertsDataStore.edit { preferences ->
                val current = preferences[ALERTS].orEmpty().mapNotNull(AlertLog::decode)
                preferences[ALERTS] = transform(current).mapTo(LinkedHashSet(), AlertLog::encode)
            }
        } catch (e: IOException) {
            Log.w("vaultBoard", "Alerts: ${e.javaClass.name}")
        }
    }
}
