// core-ids/src/main/kotlin/com/vaultboard/coreids/AlertLog.kt

package com.vaultboard.coreids

/** Rules of the alert history, without Android. */
internal object AlertLog {

    private const val MAX_ENTRIES = 50
    private const val SEPARATOR = '\u001F'

    /** Records what was detected. What is already known keeps its switch, even if it had disappeared. */
    fun record(log: List<Alert>, risks: Set<Risk>, now: Long, mutedAtFirst: Set<RiskType>): List<Alert> {
        val known = log.associateBy { it.risk }
        val seen = risks.map { risk ->
            known[risk]?.copy(risk = risk, lastSeen = now)
                ?: Alert(risk, firstSeen = now, lastSeen = now, muted = risk.type in mutedAtFirst)
        }
        return (seen + log.filter { it.risk !in risks }.sortedByDescending { it.lastSeen }).take(MAX_ENTRIES)
    }

    fun setMuted(log: List<Alert>, risk: Risk, muted: Boolean): List<Alert> =
        log.map { if (it.risk == risk) it.copy(muted = muted) else it }

    fun encode(alert: Alert): String = listOf(
        alert.risk.type.name, alert.firstSeen, alert.lastSeen, alert.muted,
        alert.risk.detail.clean(), alert.risk.label.clean()
    ).joinToString(SEPARATOR.toString())

    /** null if the entry cannot be understood: it is discarded, and the risk will alert again. */
    fun decode(entry: String): Alert? {
        val parts = entry.split(SEPARATOR)
        if (parts.size != 6) return null
        return Alert(
            risk = Risk(RiskType.entries.find { it.name == parts[0] } ?: return null, parts[4], parts[5]),
            firstSeen = parts[1].toLongOrNull() ?: return null,
            lastSeen = parts[2].toLongOrNull() ?: return null,
            muted = parts[3].toBooleanStrictOrNull() ?: return null
        )
    }

    private fun String.clean() = replace(SEPARATOR, ' ')
}
