// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/VaultScreen.kt

package com.vaultboard.feature.vault

import android.content.res.Resources
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.coredomain.model.VaultItem
import com.vaultboard.coredomain.model.VaultItemSummary
import com.vaultboard.coredomain.model.VaultSender
import com.vaultboard.coredomain.model.VaultText
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.ui.dateTimeText
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.files.PickFileButton
import com.vaultboard.coresession.files.saveToDownloads
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.ConfirmAction
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.EmptyState
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.SelectField

private sealed class VaultStep {
    object Locked : VaultStep()
    object Loading : VaultStep()
    object Listing : VaultStep()
    data class Viewing(val item: VaultItem) : VaultStep()
    data class ConfirmingDelete(val item: VaultItem) : VaultStep()
    data class ConfirmingExport(val item: VaultFile) : VaultStep()

    /** The received file could not be saved. */
    data class Rejected(val result: ImportResult.Rejected) : VaultStep()
    data class Error(@param:StringRes val message: Int) : VaultStep()
}

@Composable
internal fun VaultScreen(
    level: SecurityLevel,
    entryController: EntryController,
    controller: VaultController,
    requestedSender: VaultSender?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val key = rememberHighKey()
    var step by remember {
        mutableStateOf(if (level == SecurityLevel.HIGH) VaultStep.Locked else VaultStep.Loading)
    }
    var items by remember { mutableStateOf(emptyList<VaultItemSummary>()) }
    var receiveError by remember { mutableStateOf<Int?>(null) }
    var sender by remember(requestedSender) { mutableStateOf(requestedSender) }

    fun run(action: suspend () -> VaultStep) {
        step = VaultStep.Loading
        scope.launchCatching(onError = { step = VaultStep.Error(it.userMessage()) }) { step = action() }
    }

    fun load() = run {
        items = controller.list(key.value)
        VaultStep.Listing
    }

    /** An unexpected failure keeps the file: Retry tries again. */
    fun import(file: File) = run {
        when (val result = controller.import(file, key.value)) {
            is ImportResult.Stored -> {
                IncomingFile.finish(file)
                items = controller.list(key.value)
                VaultStep.Viewing(result.item)
            }
            is ImportResult.Rejected -> {
                IncomingFile.finish(file)
                VaultStep.Rejected(result)
            }
        }
    }

    fun start() {
        val file = IncomingFile.pending.value
        if (file != null) import(file) else load()
    }

    LaunchedEffect(Unit) {
        if (level != SecurityLevel.HIGH) start()
        // Those arriving from another app while the list is visible; otherwise, they wait until it is shown again.
        IncomingFile.pending.drop(1).filterNotNull().collect { if (step is VaultStep.Listing) start() }
    }

    fun showList() {
        if (IncomingFile.pending.value != null) start() else step = VaultStep.Listing
    }

    fun receive(uri: Uri) {
        step = VaultStep.Loading
        scope.launchCatching(onError = { step = VaultStep.Error(it.userMessage()) }) {
            val result = IncomingFile.receive(context, uri)
            if (result == IncomingFile.Result.READY) {
                start()
            } else {
                receiveError = result.error
                step = VaultStep.Listing
            }
        }
    }

    when (val current = step) {
        is VaultStep.Locked -> MenuScreen(
            title = stringResource(R.string.vault_title),
            description = stringResource(R.string.vault_unlock_description),
            blocks = listOf {
                SecurityAuthBlock(
                    mode = AuthBlockMode.CRITICAL_ACTION,
                    currentLevel = level,
                    entryController = entryController,
                    onReady = {
                        key.replace(it.freshDbKey)
                        start()
                    },
                    onCancelled = {}
                )
            }
        )

        is VaultStep.Loading -> MenuScreen(
            title = stringResource(R.string.vault_title),
            blocks = listOf { LoadingBlock(stringResource(R.string.loading)) }
        )

        is VaultStep.Listing -> VaultList(
            items = items,
            sender = sender,
            receiveError = receiveError,
            onSenderSelected = { sender = it },
            onOpenPicker = { receiveError = null },
            onFilePicked = ::receive,
            onOpen = { item -> run { VaultStep.Viewing(controller.open(item.id, key.value)) } }
        )

        is VaultStep.Viewing -> ItemDetails(
            item = current.item,
            controller = controller,
            onBack = ::showList,
            onExport = { step = VaultStep.ConfirmingExport(it) },
            onDelete = { step = VaultStep.ConfirmingDelete(current.item) }
        )

        is VaultStep.ConfirmingExport -> ConfirmAction(
            title = stringResource(R.string.vault_export),
            warning = stringResource(R.string.vault_export_warning),
            destructive = false,
            level = level,
            entryController = entryController,
            onCancel = { step = VaultStep.Viewing(current.item) },
            failureMessage = R.string.vault_export_failed
        ) {
            val file = current.item.file
            // From here on, vaultBoard no longer protects that copy.
            saveToDownloads(context, file.name) { controller.decrypt(current.item, it) }
            Toast.makeText(context, R.string.qr_saved, Toast.LENGTH_SHORT).show()
            step = VaultStep.Viewing(current.item)
        }

        is VaultStep.ConfirmingDelete -> ConfirmAction(
            title = stringResource(R.string.vault_delete),
            warning = stringResource(R.string.vault_delete_warning, current.item.sender.name),
            destructive = true,
            level = level,
            entryController = entryController,
            onCancel = { step = VaultStep.Viewing(current.item) }
        ) { keyForHigh ->
            items = controller.delete(current.item, keyForHigh)
            showList()
        }

        is VaultStep.Rejected -> MenuScreen(
            title = stringResource(R.string.vault_title),
            blocks = listOf {
                ErrorBlock(
                    stringResource(current.result.reason, current.result.contactName.orEmpty()),
                    actionLabel = stringResource(R.string.action_close),
                    onAction = { start() }
                )
            }
        )

        is VaultStep.Error -> MenuScreen(
            title = stringResource(R.string.vault_title),
            blocks = listOf {
                ErrorBlock(
                    stringResource(current.message),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { start() }
                )
            }
        )
    }
}

@Composable
private fun VaultList(
    items: List<VaultItemSummary>,
    sender: VaultSender?,
    @StringRes receiveError: Int?,
    onSenderSelected: (VaultSender?) -> Unit,
    onOpenPicker: () -> Unit,
    onFilePicked: (Uri) -> Unit,
    onOpen: (VaultItemSummary) -> Unit
) {
    val everyone = stringResource(R.string.vault_all_contacts)
    // The chosen one is included even if it has nothing saved: it can be reached from its details.
    val senders = (items.map { it.sender } + listOfNotNull(sender))
        .fold(emptyList<VaultSender>()) { found, next -> if (found.any(next::isSame)) found else found + next }
        .sortedBy { it.name.lowercase() }
    val visible = if (sender == null) items else items.filter { it.sender.isSame(sender) }
    val resources = LocalResources.current

    MenuScreen(
        title = stringResource(R.string.vault_title),
        description = stringResource(R.string.vault_description),
        blocks = listOf(
            {
                PickFileButton(
                    stringResource(R.string.vault_open_file), mimeType = "*/*",
                    onOpen = onOpenPicker, onPicked = onFilePicked
                )
                receiveError?.let { ErrorText(stringResource(it)) }
                if (senders.isNotEmpty()) {
                    SelectField(
                        label = stringResource(R.string.panel_contact),
                        options = listOf(null) + senders,
                        selected = sender?.let { chosen -> senders.first(chosen::isSame) },
                        optionLabel = { it?.let(resources::senderText) ?: everyone },
                        onSelected = onSenderSelected,
                        placeholder = everyone
                    )
                }
            },
            {
                if (visible.isEmpty()) {
                    EmptyState(
                        if (sender == null) stringResource(R.string.vault_empty)
                        else stringResource(R.string.vault_empty_contact, sender.name)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visible.forEach { item ->
                            ItemCard(
                                title = item.title.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                                    .let { if (item.fileSize != null) shownFileName(it) else it },
                                description = listOfNotNull(
                                    resources.senderText(item.sender), dateTimeText(item.savedAt), item.fileSize?.let { fileSize(it) }
                                ).joinToString(" · "),
                                onClick = { onOpen(item) }
                            )
                        }
                    }
                }
            }
        )
    )
}

/** Never the name alone if unverified or if the contact no longer exists: it could be another person. */
private fun Resources.senderText(sender: VaultSender): String = when {
    sender.contactId == null -> getString(R.string.vault_sender_deleted, sender.name)
    !sender.verified -> getString(R.string.vault_sender_not_verified, sender.name)
    else -> sender.name
}

@Composable
private fun SenderWarning(sender: VaultSender) {
    if (sender.contactId == null) DescriptionText(stringResource(R.string.vault_deleted_contact, sender.name))
    else if (!sender.verified) ErrorText(stringResource(R.string.vault_not_verified, sender.name))
}

@Composable
private fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
private fun ItemDetails(
    item: VaultItem,
    controller: VaultController,
    onBack: () -> Unit,
    onExport: (VaultFile) -> Unit,
    onDelete: () -> Unit
) {
    val sender = LocalResources.current.senderText(item.sender)
    MenuScreen(
        title = when (item) {
            is VaultText -> sender
            is VaultFile -> shownFileName(item.file.name)
        },
        onBack = onBack,
        blocks = listOf(
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DescriptionText(
                        when (item) {
                            is VaultText -> dateTimeText(item.savedAt)
                            is VaultFile ->
                                listOf(sender, dateTimeText(item.savedAt), fileSize(item.file.size)).joinToString(" · ")
                        }
                    )
                    SenderWarning(item.sender)
                }
            },
            {
                when (item) {
                    is VaultText -> TextPages(remember(item) { textPages(item.text) })
                    is VaultFile -> FileContent(item, controller)
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (item is VaultFile) {
                        SecondaryButton(stringResource(R.string.vault_export), onClick = { onExport(item) })
                    }
                    DestructiveButton(stringResource(R.string.vault_delete), onClick = onDelete)
                }
            }
        )
    )
}

@Composable
private fun FileContent(item: VaultFile, controller: VaultController) {
    var preview by remember(item) { mutableStateOf<FilePreview?>(null) }
    var failed by remember(item) { mutableStateOf(false) }
    LaunchedEffect(item) {
        launchCatching(onError = { failed = true }) { preview = loadPreview(controller, item) }
    }
    val current = preview
    when {
        failed -> ErrorText(stringResource(R.string.vault_error_damaged))
        current == null -> PreviewFrame(bitmap = null, description = null) {
            LoadingBlock(stringResource(R.string.vault_decrypting))
        }
        else -> FilePreviewBlock(current)
    }
}
