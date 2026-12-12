// core-domain/src/main/kotlin/com/securekeyboard/coredomain/model/RatchetMode.kt

package com.securekeyboard.coredomain.model

/**
 * Modo de protección por contacto (definitions.md §3). [code] es el valor persistido y el que
 * viaja en Sk1Header.ratchetMode; nunca reutilizar un código.
 *
 * Reservados para el futuro: NONE = 1, DOUBLE_RATCHET = 2 — se agregan aquí junto con su
 * RatchetStrategy en core-messaging, sin tocar el resto del código.
 */
enum class RatchetMode(val code: Int) {
    SYMMETRIC(0);

    companion object {
        fun fromCode(code: Int): RatchetMode? = entries.firstOrNull { it.code == code }
    }
}
