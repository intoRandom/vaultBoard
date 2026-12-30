// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/RatchetState.kt

package com.vaultboard.coredomain.model

/**
 * Estado persistido de la sesión con un contacto. Inmutable: cada paso del ratchet produce un estado
 * nuevo que el caller persiste.
 *
 * counterSend / counterReceive son la próxima posición de cada cadena. tagKey* identifican mensajes y
 * no cambian durante la sesión. [skippedKeys] son las claves de mensajes que aún no han llegado. [answered] solo existe si la sesión
 * nació al responder una invitación. [id] = 0 significa "todavía no persistida"; una sesión más nueva tiene un id mayor.
 */
class RatchetState(
    val contactId: Long,
    val chainKeySend: ByteArray,
    val chainKeyReceive: ByteArray,
    val tagKeySend: ByteArray,
    val tagKeyReceive: ByteArray,
    val counterSend: Long = 0,
    val counterReceive: Long = 0,
    val skippedKeys: List<SkippedKey> = emptyList(),
    val answered: AnsweredInvitation? = null,
    val id: Long = 0
) {
    /**
     * Nació al responder una invitación y aún no ha llegado nada. El primer mensaje demuestra que quien invitó
     * aceptó la respuesta y, por tanto, que nadie cambió la invitación.
     */
    val unconfirmed: Boolean get() = answered != null && counterReceive == 0L

    fun copy(
        chainKeySend: ByteArray = this.chainKeySend,
        chainKeyReceive: ByteArray = this.chainKeyReceive,
        counterSend: Long = this.counterSend,
        counterReceive: Long = this.counterReceive,
        skippedKeys: List<SkippedKey> = this.skippedKeys
    ) = RatchetState(
        contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive, skippedKeys,
        answered, id
    )

    override fun toString(): String =
        "RatchetState(contactId=$contactId, counterSend=$counterSend, counterReceive=$counterReceive, " +
            "skipped=${skippedKeys.size})"
}

/**
 * Invitación de la que nació la sesión actual y el QR con que se respondió. Permite repetir la misma
 * respuesta si se perdió antes de enviarla, sin crear otra sesión.
 */
class AnsweredInvitation(
    /** Cambia si cambia cualquier parte de la invitación. */
    val code: ByteArray,
    val response: ByteArray
) {
    /** La respuesta ya dada a esta invitación, o null si es otra. */
    fun responseTo(code: ByteArray): ByteArray? = response.takeIf { this.code.contentEquals(code) }
}

/** Clave de un mensaje saltado; se elimina al usarse. */
class SkippedKey(val position: Long, val messageKey: ByteArray) {
    override fun toString(): String = "SkippedKey(position=$position)"
}
