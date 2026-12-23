// core-ids/src/main/kotlin/com/vaultboard/coreids/RiskMonitor.kt

package com.vaultboard.coreids

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Une el escáner con el historial. Una sola instancia por proceso. */
class RiskMonitor(
    context: Context,
    debugBuild: Boolean,
    /** SHA-256 (hex) del certificado oficial, o null mientras no exista: no se comprueba. */
    officialSignature: String?,
    /** Riesgos añadidos a los detectados; solo para pruebas manuales. */
    simulatedRisks: () -> Set<Risk> = { emptySet() }
) {
    private val scanner = RiskScanner(context.applicationContext, debugBuild, officialSignature, simulatedRisks)
    private val store = AlertStore(context.applicationContext)

    // En desarrollo son normales: se listan, pero no piden confirmación.
    private val mutedAtFirst =
        if (debugBuild) setOf(RiskType.DEBUGGER, RiskType.EMULATOR, RiskType.SIGNATURE) else emptySet()

    private val present = MutableStateFlow<Set<Risk>>(emptySet())

    /** Lo que el usuario ya vio en este desbloqueo. Solo en memoria. */
    private val accepted = MutableStateFlow<Set<Risk>>(emptySet())

    /** Todo lo detectado alguna vez, con lo presente primero. */
    val alerts: Flow<List<Alert>> = combine(store.log, present) { log, now ->
        log.map { it.copy(active = it.risk in now) }.sortedByDescending { it.active }
    }

    /** Escanea y devuelve las alertas presentes sin silenciar. */
    suspend fun scan(): List<Alert> {
        val risks = scanner.scan()
        val now = System.currentTimeMillis()
        store.update { AlertLog.record(it, risks, now, mutedAtFirst) }
        present.value = risks
        // Sobre lo guardado y no solo lo guardado: si el disco falló, el riesgo debe avisar igual.
        return AlertLog.record(store.log.first(), risks, now, mutedAtFirst)
            .filter { it.risk in risks && !it.muted }
            .map { it.copy(active = true) }
    }

    /** Escaneo de un desbloqueo nuevo: lo visto en los anteriores deja de contar. */
    suspend fun scanForUnlock(): List<Alert> {
        accepted.value = emptySet()
        return scan()
    }

    /** Con una sesión abierta: ¿apareció algo que el usuario no ha visto? */
    suspend fun hasUnseenAlerts(): Boolean = scan().any { it.risk !in accepted.value }

    fun accept(alerts: List<Alert>) {
        accepted.value += alerts.map { it.risk }
    }

    suspend fun setMuted(alert: Alert, muted: Boolean) {
        accept(listOf(alert)) // se está viendo en la lista: volver a activarla no debe cerrar la sesión
        store.update { AlertLog.setMuted(it, alert.risk, muted) }
    }
}
