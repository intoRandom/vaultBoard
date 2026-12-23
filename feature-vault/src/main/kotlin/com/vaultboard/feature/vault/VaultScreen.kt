// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/VaultScreen.kt

package com.vaultboard.feature.vault

import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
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
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.lifecycle.ExternalFlow
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.EmptyState
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.SelectField

/** Key de High, viva solo mientras la vista está abierta, igual que en el panel (definitions.md §5.4). */
private class VaultKey {
    var value: ByteArray? = null
        private set

    fun replace(key: ByteArray?) {
        value?.fill(0)
        value = key
    }
}

private sealed class VaultStep {
    object Locked : VaultStep()
    object Loading : VaultStep()
    object Listing : VaultStep()
    data class Viewing(val item: VaultItem, @param:StringRes val error: Int? = null) : VaultStep()
    data class ConfirmingDelete(val item: VaultItem) : VaultStep()
    data class ConfirmingExport(val item: VaultFile, val authorizing: Boolean = false) : VaultStep()

    /** El archivo recibido no se pudo guardar. */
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
    val key = remember { VaultKey() }
    var step by remember {
        mutableStateOf(if (level == SecurityLevel.HIGH) VaultStep.Locked else VaultStep.Loading)
    }
    var items by remember { mutableStateOf(emptyList<VaultItemSummary>()) }
    var receiveError by remember { mutableStateOf<Int?>(null) }
    var sender by remember(requestedSender) { mutableStateOf(requestedSender) }

    DisposableEffect(Unit) { onDispose { key.replace(null) } }
    OnSessionInvalidated { key.replace(null) }

    fun run(action: suspend () -> VaultStep) {
        step = VaultStep.Loading
        scope.launchCatching(onError = { step = VaultStep.Error(it.userMessage()) }) { step = action() }
    }

    fun load() = run {
        items = controller.list(key.value)
        VaultStep.Listing
    }

    /** Un fallo inesperado conserva el archivo: Retry vuelve a intentarlo. */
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
        // Los que lleguen con la vista ya abierta (Open file).
        IncomingFile.pending.drop(1).filterNotNull().collect { if (step !is VaultStep.Locked) import(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            step = VaultStep.Loading
            receiveError = null
            scope.launchCatching(onError = { step = VaultStep.Error(it.userMessage()) }) {
                val result = IncomingFile.receive(context, uri)
                if (result != IncomingFile.Result.READY) {
                    receiveError = result.error
                    step = VaultStep.Listing
                }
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
            onOpenFile = {
                receiveError = null
                ExternalFlow.launch { picker.launch("*/*") }
            },
            onOpen = { item -> run { VaultStep.Viewing(controller.open(item.id, key.value)) } }
        )

        is VaultStep.Viewing -> ItemDetails(
            item = current.item,
            error = current.error,
            controller = controller,
            onBack = { step = VaultStep.Listing },
            onExport = { step = VaultStep.ConfirmingExport(it) },
            onDelete = { step = VaultStep.ConfirmingDelete(current.item) }
        )

        is VaultStep.ConfirmingExport -> MenuScreen(
            title = stringResource(R.string.vault_export),
            description = stringResource(R.string.vault_export_warning),
            onBack = { step = VaultStep.Viewing(current.item) },
            blocks = listOf {
                if (current.authorizing) {
                    SecurityAuthBlock(
                        mode = AuthBlockMode.CRITICAL_ACTION,
                        currentLevel = level,
                        entryController = entryController,
                        onReady = { result ->
                            result.freshDbKey?.fill(0) // la clave del archivo ya está cargada
                            step = VaultStep.Loading
                            scope.launchCatching(onError = {
                                step = VaultStep.Viewing(current.item, R.string.vault_export_failed)
                            }) {
                                exportToDownloads(context, controller, current.item)
                                Toast.makeText(context, R.string.qr_saved, Toast.LENGTH_SHORT).show()
                                step = VaultStep.Viewing(current.item)
                            }
                        },
                        onCancelled = { step = VaultStep.ConfirmingExport(current.item) }
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        PrimaryButton(
                            stringResource(R.string.vault_export),
                            onClick = { step = current.copy(authorizing = true) }
                        )
                        SecondaryButton(
                            stringResource(R.string.action_cancel),
                            onClick = { step = VaultStep.Viewing(current.item) }
                        )
                    }
                }
            }
        )

        is VaultStep.Rejected -> MenuScreen(
            title = stringResource(R.string.vault_title),
            blocks = listOf {
                ErrorBlock(
                    stringResource(current.result.reason, current.result.contactName.orEmpty()),
                    actionLabel = stringResource(R.string.action_close),
                    onAction = { load() }
                )
            }
        )

        is VaultStep.ConfirmingDelete -> MenuScreen(
            title = stringResource(R.string.vault_delete),
            description = stringResource(R.string.vault_delete_warning, current.item.sender.name),
            onBack = { step = VaultStep.Viewing(current.item) },
            blocks = listOf {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    DestructiveButton(stringResource(R.string.vault_delete), onClick = {
                        run {
                            items = controller.delete(current.item, key.value)
                            VaultStep.Listing
                        }
                    })
                    SecondaryButton(
                        stringResource(R.string.action_cancel),
                        onClick = { step = VaultStep.Viewing(current.item) }
                    )
                }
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
    onOpenFile: () -> Unit,
    onOpen: (VaultItemSummary) -> Unit
) {
    val everyone = stringResource(R.string.vault_all_contacts)
    // El elegido se incluye aunque no tenga nada guardado: se puede llegar desde sus datos.
    val senders = (items.map { it.sender } + listOfNotNull(sender)).distinct().sortedBy { it.name.lowercase() }
    val visible = if (sender == null) items else items.filter { it.sender == sender }

    MenuScreen(
        title = stringResource(R.string.vault_title),
        description = stringResource(R.string.vault_description),
        blocks = listOf(
            {
                SecondaryButton(stringResource(R.string.vault_open_file), onClick = onOpenFile)
                receiveError?.let { ErrorText(stringResource(it)) }
                if (senders.isNotEmpty()) {
                    SelectField(
                        label = stringResource(R.string.panel_contact),
                        options = listOf(null) + senders,
                        selected = sender,
                        optionLabel = { it?.name ?: everyone },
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
                                title = item.title.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty(),
                                description = listOfNotNull(
                                    item.sender.name, savedAt(item.savedAt), item.fileSize?.let { fileSize(it) }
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

@Composable
private fun savedAt(time: Long): String = DateUtils.formatDateTime(
    LocalContext.current, time,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
)

@Composable
private fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
private fun ItemDetails(
    item: VaultItem,
    @StringRes error: Int?,
    controller: VaultController,
    onBack: () -> Unit,
    onExport: (VaultFile) -> Unit,
    onDelete: () -> Unit
) {
    MenuScreen(
        title = when (item) {
            is VaultText -> item.sender.name
            is VaultFile -> item.file.name
        },
        onBack = onBack,
        blocks = listOf(
            {
                DescriptionText(
                    when (item) {
                        is VaultText -> savedAt(item.savedAt)
                        is VaultFile ->
                            listOf(item.sender.name, savedAt(item.savedAt), fileSize(item.file.size)).joinToString(" · ")
                    }
                )
            },
            {
                when (item) {
                    is VaultText -> SelectionContainer { Text(item.text) }
                    is VaultFile -> FileContent(item, controller)
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    error?.let { ErrorText(stringResource(it)) }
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
        current == null -> LoadingBlock(stringResource(R.string.vault_decrypting))
        else -> FilePreviewBlock(current)
    }
}
