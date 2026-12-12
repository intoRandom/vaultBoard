// core-domain/src/main/kotlin/com/securekeyboard/coredomain/model/SecurityLevel.kt

package com.securekeyboard.coredomain.model

/**
 * Nivel de seguridad global (definitions.md §4.2). El orden importa: se persiste por ordinal
 * en app_settings y en DataStore — agregar valores solo al final.
 */
enum class SecurityLevel {
    LOW,
    MEDIUM,
    HIGH
}
