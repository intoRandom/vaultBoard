// core-domain/src/main/kotlin/com/vaultboard/coredomain/model/VaultItem.kt

package com.vaultboard.coredomain.model

/**
 * Who sent something saved in the vault. [contactId] is null if the contact was deleted: what was saved is
 * kept with the last [name] it had. [verified]: whether its security code has been compared as of now.
 */
data class VaultSender(val contactId: Long?, val name: String, val verified: Boolean) {

    /** The same sender even if the name or verification changes, and different from another with the same name. */
    fun isSame(other: VaultSender): Boolean =
        contactId == other.contactId && (contactId != null || name == other.name)
}

/** Something received and saved in the vault (docs/design.md §15). */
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
 * Data of a saved file. Its content stays encrypted on disk, as [storedName], and is opened with
 * [key]. [size] is the size of the original.
 */
class StoredFile(val name: String, val mimeType: String, val size: Long, val storedName: String, val key: ByteArray)

/** Projection for the list. [title]: file name or beginning of the text. [fileSize] is null for texts. */
data class VaultItemSummary(
    val id: Long, val sender: VaultSender, val savedAt: Long, val title: String, val fileSize: Long?
)
