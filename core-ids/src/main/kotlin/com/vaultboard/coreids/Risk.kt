// core-ids/src/main/kotlin/com/vaultboard/coreids/Risk.kt

package com.vaultboard.coreids

/** Los nombres se guardan en disco: no renombrar. */
enum class RiskType { ROOT, TAMPERING, DEBUGGER, SIGNATURE, EMULATOR, ACCESSIBILITY }

/**
 * Condición que compromete la ejecución. [detail] distingue varias del mismo tipo (el servicio de
 * accesibilidad y la firma de su app); [label] es su nombre visible y no cuenta para la identidad.
 */
class Risk(val type: RiskType, val detail: String = "", val label: String = "") {
    override fun equals(other: Any?) = other is Risk && other.type == type && other.detail == detail
    override fun hashCode() = 31 * type.hashCode() + detail.hashCode()
    override fun toString() = "$type:$detail"
}

/** Detección guardada. [muted]: el usuario la reconoce y no quiere que se le avise. */
data class Alert(
    val risk: Risk,
    val firstSeen: Long,
    val lastSeen: Long,
    val muted: Boolean,
    /** Sigue presente en el último escaneo. */
    val active: Boolean = false
)
