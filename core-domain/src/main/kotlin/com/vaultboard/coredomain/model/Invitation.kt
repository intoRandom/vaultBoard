// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/Invitation.kt

package com.vaultboard.coredomain.model

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** Cuánto vale una invitación; se elige al crearla (definitions.md §8). Lista cerrada: nunca hay "sin límite". */
enum class InvitationValidity(val millis: Long) {
    MINUTES_15(15 * MINUTE),
    HOUR_1(HOUR),
    HOURS_24(24 * HOUR),
    DAYS_7(7 * 24 * HOUR);

    companion object {
        val DEFAULT = HOURS_24
    }
}

/** Intervalo en el que vale una invitación, en milisegundos desde 1970. */
data class InvitationPeriod(val createdAt: Long, val expiresAt: Long) {

    enum class Status {
        VALID, EXPIRED,

        /** Creada "en el futuro": uno de los relojes está mal. */
        CLOCK_MISMATCH
    }

    /** [tolerance] compensa la diferencia entre dos relojes; quien invitó usa el suyo y no la necesita al caducar. */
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
 * Invitación propia sin responder. Sirve para una sola respuesta: se borra al usarla, al cancelarla o al
 * caducar, y con ella sus claves temporales.
 */
class PendingInvitation(
    val id: Long = 0,
    /** Identifica la invitación dentro de la respuesta. */
    val code: ByteArray,
    val ratchetMode: RatchetMode,
    val period: InvitationPeriod,
    /** El contenido exacto del QR: para volver a mostrarlo y para comprobar el sello. */
    val payload: ByteArray,
    val ephemeralPrivateKey: ByteArray,
    /** Solo post-cuántico. */
    val kemPrivateKey: ByteArray?
) {
    override fun toString(): String = "PendingInvitation(id=$id, ratchetMode=$ratchetMode, period=$period)"
}

/** Proyección para la lista: sin claves. */
data class InvitationSummary(val id: Long, val ratchetMode: RatchetMode, val period: InvitationPeriod)
