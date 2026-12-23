// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/RatchetState.kt

package com.vaultboard.coredomain.model

/**
 * Estado persistido de la sesión con un contacto. Inmutable: cada paso del ratchet produce un estado
 * nuevo que el caller persiste.
 *
 * counterSend / counterReceive son la próxima posición de cada cadena. tagKey* identifican mensajes y
 * no cambian durante la sesión. [skippedKeys] son las claves de mensajes que aún no han llegado. [answered] solo existe si la sesión
 * nació al responder una invitación.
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
    val answered: AnsweredInvitation? = null
) {
    fun copy(
        chainKeySend: ByteArray = this.chainKeySend,
        chainKeyReceive: ByteArray = this.chainKeyReceive,
        counterSend: Long = this.counterSend,
        counterReceive: Long = this.counterReceive,
        skippedKeys: List<SkippedKey> = this.skippedKeys
    ) = RatchetState(
        contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive, skippedKeys,
        answered
    )

    override fun toString(): String =
        "RatchetState(contactId=$contactId, counterSend=$counterSend, counterReceive=$counterReceive, " +
            "skipped=${skippedKeys.size})"
}

/**
 * Invitación de la que nació la sesión actual y el nonce con que se respondió. Permite repetir la misma
 * respuesta si el QR se perdió antes de enviarlo, sin crear otra sesión.
 */
class AnsweredInvitation(
    val initNonce: ByteArray,
    val responseNonce: ByteArray,
    /** Solo post-cuántico: es aleatorio, así que repetir la respuesta exige guardarlo. */
    val kemCiphertext: ByteArray? = null
) {
    /** Una sesión anterior nunca se recupera: solo vale la invitación de la sesión actual. */
    fun isFor(initNonce: ByteArray): Boolean = this.initNonce.contentEquals(initNonce)

    /** Nonce ya usado para esta invitación, o null si es otra. */
    fun responseNonceFor(initNonce: ByteArray): ByteArray? = responseNonce.takeIf { isFor(initNonce) }
}

/** Clave de un mensaje saltado; se elimina al usarse. */
class SkippedKey(val position: Long, val messageKey: ByteArray) {
    override fun toString(): String = "SkippedKey(position=$position)"
}
