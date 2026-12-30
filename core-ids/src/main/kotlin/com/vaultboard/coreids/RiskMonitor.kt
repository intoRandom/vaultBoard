// core-ids/src/main/kotlin/com/vaultboard/coreids/RiskMonitor.kt

package com.vaultboard.coreids

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** Joins the scanner with the history. A single instance per process. */
class RiskMonitor(
    context: Context,
    debugBuild: Boolean,
    /** SHA-256 (hex) of the official certificate, or null while there is none: it is not checked. */
    officialSignature: String?,
    /** Risks added to the detected ones; for manual testing only. */
    simulatedRisks: () -> Set<Risk> = { emptySet() }
) {
    private val scanner = RiskScanner(context.applicationContext, debugBuild, officialSignature, simulatedRisks)
    private val store = AlertStore(context.applicationContext)

    // Normal during development: they are listed, but don't ask for confirmation.
    private val mutedAtFirst =
        if (debugBuild) setOf(RiskType.DEBUGGER, RiskType.EMULATOR, RiskType.SIGNATURE) else emptySet()

    private val present = MutableStateFlow<Set<Risk>>(emptySet())

    /** What the user already saw in this unlock. In memory only. */
    private val accepted = MutableStateFlow<Set<Risk>>(emptySet())

    /** Everything ever detected, with what is present first. */
    val alerts: Flow<List<Alert>> = combine(store.log, present) { log, now ->
        log.map { it.copy(active = it.risk in now) }.sortedByDescending { it.active }
    }

    /** Scans and returns the alerts that are present and not muted. */
    suspend fun scan(): List<Alert> {
        val risks = scanner.scan()
        val now = System.currentTimeMillis()
        store.update { AlertLog.record(it, risks, now, mutedAtFirst) }
        present.value = risks
        // Based on what was detected and not only on what was stored: if the disk failed, the risk must still alert.
        return AlertLog.record(store.log.first(), risks, now, mutedAtFirst)
            .filter { it.risk in risks && !it.muted }
            .map { it.copy(active = true) }
    }

    /** Scan for a new unlock: what was seen in previous ones no longer counts. */
    suspend fun scanForUnlock(): List<Alert> {
        accepted.value = emptySet()
        return scan()
    }

    /** With an open session: did something appear that the user has not seen? */
    suspend fun hasUnseenAlerts(): Boolean = scan().any { it.risk !in accepted.value }

    fun accept(alerts: List<Alert>) {
        accepted.value += alerts.map { it.risk }
    }

    suspend fun setMuted(alert: Alert, muted: Boolean) {
        accept(listOf(alert)) // it is being viewed in the list: turning it back on must not close the session
        store.update { AlertLog.setMuted(it, alert.risk, muted) }
    }
}
