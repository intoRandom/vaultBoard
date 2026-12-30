// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/Invitation.kt

package com.vaultboard.coredomain.model

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** How long an invitation is valid; chosen when creating it (definitions.md §8). Closed list: there is never a "no limit". */
enum class InvitationValidity(val millis: Long) {
    MINUTES_15(15 * MINUTE),
    HOUR_1(HOUR),
    HOURS_24(24 * HOUR),
    DAYS_7(7 * 24 * HOUR);

    companion object {
        val DEFAULT = HOURS_24
    }
}

/** Interval in which an invitation is valid, in milliseconds since 1970. */
data class InvitationPeriod(val createdAt: Long, val expiresAt: Long) {

    enum class Status {
        VALID, EXPIRED,

        /** Created "in the future": one of the clocks is wrong. */
        CLOCK_MISMATCH
    }

    /** [tolerance] compensates for the difference between two clocks; the inviter uses their own and needs none for expiry. */
    fun statusAt(now: Long, tolerance: Long = 0): Status = when {
        now >= expiresAt + tolerance -> Status.EXPIRED
        now < createdAt - CLOCK_TOLERANCE -> Status.CLOCK_MISMATCH
        else -> Status.VALID
    }

    companion object {
        const val CLOCK_TOLERANCE = 5 * MINUTE
    }
}

/**
 * An own invitation not answered yet. Valid for a single response: it is erased when used, cancelled or
 * expired, and its ephemeral keys with it.
 */
class PendingInvitation(
    val id: Long = 0,
    /** Identifies the invitation inside the response. */
    val code: ByteArray,
    val ratchetMode: RatchetMode,
    val period: InvitationPeriod,
    /** The exact content of the QR: to show it again and to check the seal. */
    val payload: ByteArray,
    val ephemeralPrivateKey: ByteArray,
    /** Post-quantum only. */
    val kemPrivateKey: ByteArray?
) {
    override fun toString(): String = "PendingInvitation(id=$id, ratchetMode=$ratchetMode, period=$period)"
}

/** Projection for the list: no keys. */
data class InvitationSummary(val id: Long, val ratchetMode: RatchetMode, val period: InvitationPeriod)
