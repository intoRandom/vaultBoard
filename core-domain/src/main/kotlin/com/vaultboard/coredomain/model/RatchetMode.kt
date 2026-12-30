// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/RatchetMode.kt

package com.vaultboard.coredomain.model

/**
 * A contact's encryption type; chosen when creating it and never changed (definitions.md §4). [code] is the
 * persisted value and the one that travels in Sk1Header.ratchetMode; never reuse a code.
 *
 * Reserved: 1 ("no ratchet", discarded) and 2 (DOUBLE_RATCHET, future) — add them here together with
 * their RatchetStrategy in core-messaging.
 */
enum class RatchetMode(val code: Int) {
    /** "Standard": initial keys from X25519 and a symmetric ratchet. */
    SYMMETRIC(0),

    /** The same ratchet, with initial keys from X25519 + ML-KEM-768 (definitions.md §9). */
    POST_QUANTUM(3);

    /**
     * Whoever answers the invitation cannot write until they receive the first message: they don't know
     * whether someone changed the ML-KEM key on the way, and only the inviter detects it (definitions.md §8).
     */
    val responderWaitsForFirstMessage: Boolean get() = this == POST_QUANTUM

    companion object {
        fun fromCode(code: Int): RatchetMode? = entries.firstOrNull { it.code == code }
    }
}
