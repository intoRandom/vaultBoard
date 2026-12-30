// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/SecurityLevel.kt

package com.vaultboard.coredomain.model

/**
 * Global security level (definitions.md §4.2). Order matters: it is persisted by ordinal
 * in app_settings and DataStore — only add values at the end.
 */
enum class SecurityLevel {
    LOW,
    MEDIUM,
    HIGH
}
