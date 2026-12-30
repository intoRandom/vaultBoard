// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/RatchetMode.kt

package com.vaultboard.coredomain.model

/**
 * Tipo de encriptación de un contacto; se elige al crearlo y no cambia (definitions.md §4). [code] es el valor persistido y el que
 * viaja en Sk1Header.ratchetMode; nunca reutilizar un código.
 *
 * Reservados: 1 ("sin ratchet", descartado) y 2 (DOUBLE_RATCHET, futuro) — se agregan aquí junto con
 * su RatchetStrategy en core-messaging.
 */
enum class RatchetMode(val code: Int) {
    /** "Standard": claves iniciales de X25519 y ratchet simétrico. */
    SYMMETRIC(0),

    /** El mismo ratchet, con claves iniciales de X25519 + ML-KEM-768 (definitions.md §9). */
    POST_QUANTUM(3);

    /**
     * Quien responde a la invitación no puede escribir hasta recibir el primer mensaje: no sabe si alguien
     * cambió la clave ML-KEM por el camino, y solo quien invitó lo detecta (definitions.md §8).
     */
    val responderWaitsForFirstMessage: Boolean get() = this == POST_QUANTUM

    companion object {
        fun fromCode(code: Int): RatchetMode? = entries.firstOrNull { it.code == code }
    }
}
