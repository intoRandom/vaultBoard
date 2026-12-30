// core-ids/src/main/kotlin/com/vaultboard/coreids/Risk.kt

package com.vaultboard.coreids

/** The names are stored on disk: do not rename. */
enum class RiskType { ROOT, TAMPERING, DEBUGGER, SIGNATURE, EMULATOR, ACCESSIBILITY }

/**
 * Condition that compromises execution. [detail] tells apart several of the same type (the accessibility
 * service and its app's signature); [label] is its visible name and does not count for identity.
 */
class Risk(val type: RiskType, val detail: String = "", val label: String = "") {
    override fun equals(other: Any?) = other is Risk && other.type == type && other.detail == detail
    override fun hashCode() = 31 * type.hashCode() + detail.hashCode()
    override fun toString() = "$type:$detail"
}

/** Stored detection. [muted]: the user recognizes it and does not want to be alerted. */
data class Alert(
    val risk: Risk,
    val firstSeen: Long,
    val lastSeen: Long,
    val muted: Boolean,
    /** Still present in the last scan. */
    val active: Boolean = false
)
