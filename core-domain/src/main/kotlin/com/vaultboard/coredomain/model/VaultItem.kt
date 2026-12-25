// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/VaultItem.kt

package com.vaultboard.coredomain.model

/**
 * Quién envió algo guardado en el vault. [contactId] es null si el contacto se eliminó: lo guardado se
 * conserva con el último [name] que tuvo. [verified]: si ahora se ha comparado su código de seguridad.
 */
data class VaultSender(val contactId: Long?, val name: String, val verified: Boolean) {

    /** El mismo remitente aunque cambie de nombre o de verificación, y distinto de otro con igual nombre. */
    fun isSame(other: VaultSender): Boolean =
        contactId == other.contactId && (contactId != null || name == other.name)
}

/** Algo recibido y guardado en el vault (definitions.md §15). */
sealed interface VaultItem {
    val id: Long
    val sender: VaultSender
    val savedAt: Long
}

class VaultText(
    override val id: Long, override val sender: VaultSender, override val savedAt: Long, val text: String
) : VaultItem

class VaultFile(
    override val id: Long, override val sender: VaultSender, override val savedAt: Long, val file: StoredFile
) : VaultItem

/**
 * Datos de un archivo guardado. Su contenido sigue cifrado en disco, como [storedName], y se abre con
 * [key]. [size] es el tamaño del original.
 */
class StoredFile(val name: String, val mimeType: String, val size: Long, val storedName: String, val key: ByteArray)

/** Proyección para la lista. [title]: nombre del archivo o principio del texto. [fileSize] es null en textos. */
data class VaultItemSummary(
    val id: Long, val sender: VaultSender, val savedAt: Long, val title: String, val fileSize: Long?
)
