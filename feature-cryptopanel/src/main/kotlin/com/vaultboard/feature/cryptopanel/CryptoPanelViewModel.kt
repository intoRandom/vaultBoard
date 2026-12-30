// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelViewModel.kt

package com.vaultboard.feature.cryptopanel

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vaultboard.corecrypto.FileCipher
import com.vaultboard.corecrypto.FileTooLargeException
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coreformat.VltbFile
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.AppEntryDecision
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.ui.AuthBlockResult
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.HighKey
import com.vaultboard.coresession.vault.LockReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Typing counts as activity, but without rescheduling the alarm on every key. */
private const val TIMER_RESET_INTERVAL_MS = 10_000L

/** What the crypto panel shows (definitions.md §7.2). */
sealed class CryptoPanelUiState {
    object Loading : CryptoPanelUiState()
    object EncryptingFile : CryptoPanelUiState()
    data class Locked(val level: SecurityLevel) : CryptoPanelUiState()
    data class Unlocked(val panelState: CryptoPanelState) : CryptoPanelUiState()
    object NeedsSetup : CryptoPanelUiState()
    data class Error(@param:StringRes val message: Int) : CryptoPanelUiState()
}

/** Saving to the vault of the message being read. */
enum class SaveState { NOT_SAVED, SAVING, SAVED, FAILED }

enum class AttachmentError { TOO_LARGE, FAILED }

/**
 * State and actions of the panel. It survives configuration changes; when the panel closes it is
 * destroyed, and with it High's key, the message and whatever was decrypted.
 */
class CryptoPanelViewModel(
    private val session: SessionComponents,
    private val controller: CryptoPanelController,
    private val pendingInsertion: PendingInsertion,
    private val outgoingFiles: OutgoingFiles
) : ViewModel() {

    val entryController = session.newEntryController()

    var uiState by mutableStateOf<CryptoPanelUiState>(CryptoPanelUiState.Loading)
        private set
    var message by mutableStateOf("")
        private set
    var selectedContactId by mutableStateOf<Long?>(null)
        private set

    /** When replying, the recipient is whoever wrote and cannot be changed. */
    var contactLocked by mutableStateOf(false)
        private set

    var saveState by mutableStateOf(SaveState.NOT_SAVED)
        private set

    /** If there is a file, it is sent instead of the message. */
    var attachment by mutableStateOf<Attachment?>(null)
        private set
    var attachmentError by mutableStateOf<AttachmentError?>(null)
        private set

    /** Why the unlock is requested again without closing the panel. */
    var lockReason: LockReason? = null
        private set

    private val _fileToShare = MutableStateFlow<Uri?>(null)
    /** File already encrypted: the screen shares it and closes. */
    val fileToShare: StateFlow<Uri?> = _fileToShare

    val contacts: List<ContactSummary>
        get() = session.mainDataController.data.value.contacts

    /** App the encrypted text returns to. */
    var hostPackage: String? = null

    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed

    /** High only: key from the login, alive while the panel is open (definitions.md §5.4). */
    private val highKey = HighKey()

    private var started = false
    private var job: Job? = null
    private var lastTimerReset = 0L

    fun start() {
        if (started) return
        started = true
        session.sessionGuard.enterForegroundContext()
        launchWork {
            try {
                lockIfNewAlerts()
            } finally {
                // Afterwards: that invalidation must ask for the unlock here; the others close the panel.
                viewModelScope.launch { session.sessionVault.invalidations.collect { onInvalidated(it) } }
            }
            resolveState()
        }
    }

    /** Session open from before: if an alert appeared, the user must log in again to see it. */
    private suspend fun lockIfNewAlerts() {
        if (session.sessionVault.isSessionActive.value && session.riskMonitor.hasUnseenAlerts()) {
            session.sessionVault.invalidate(LockReason.NEW_ALERT)
        }
    }

    /** Leaving closes the panel. If the picker's time ran out, the user is still here and can log in again. */
    fun lock(reason: LockReason) {
        if (reason == LockReason.PICKER_TIMEOUT) session.sessionVault.invalidate(reason) else close()
    }

    private fun onInvalidated(reason: LockReason) {
        if (reason != LockReason.PICKER_TIMEOUT) return close()
        lockReason = reason
        forgetContent()
        selectedContactId = null
        contactLocked = false
        saveState = SaveState.NOT_SAVED
        retry()
    }

    private fun forgetContent() {
        highKey.clear()
        uiState = CryptoPanelUiState.Loading // may contain the message that was read
        message = ""
        removeAttachment()
    }

    private suspend fun resolveState() {
        if (highKey.value != null || session.sessionVault.isSessionActive.value) {
            uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(highKey.value))
            return
        }
        uiState = when (val decision = entryController.evaluateEntry()) {
            is AppEntryDecision.NeedsWizard -> CryptoPanelUiState.NeedsSetup
            is AppEntryDecision.NeedsPassphrase -> CryptoPanelUiState.Locked(decision.level)
            is AppEntryDecision.ReadyForBiometricGate -> CryptoPanelUiState.Locked(decision.level)
        }
    }

    fun onAuthReady(level: SecurityLevel, result: AuthBlockResult.Ready) {
        uiState = CryptoPanelUiState.Loading
        launchWork {
            val key = entryController.completeUnlock(
                level,
                requireNotNull(result.authenticatedCipher),
                requireNotNull(result.currentInnerWrapped),
                result.lockCount
            )
            highKey.replace(key)
            session.sessionGuard.enterForegroundContext()
            entryController.syncLevelAndLoadMainData(session.mainDataController, key)
            uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(key))
        }
    }

    fun onMessageChange(value: String) {
        message = value
        val now = SystemClock.elapsedRealtime()
        if (now - lastTimerReset > TIMER_RESET_INTERVAL_MS) {
            lastTimerReset = now
            session.sessionGuard.resetTimer()
        }
    }

    fun onContactSelected(contact: ContactSummary) {
        selectedContactId = contact.id
    }

    fun encrypt() {
        val contactId = selectedContactId ?: return
        val host = hostPackage ?: return
        // A second tap while encrypting would generate two messages.
        if (uiState !is CryptoPanelUiState.Unlocked) return
        uiState = CryptoPanelUiState.Loading
        launchWork {
            // The ratchet already advanced when encrypting: even if the panel closes, the text must not be lost.
            withContext(NonCancellable) {
                pendingInsertion.put(controller.encrypt(contactId, message, highKey.value), host)
            }
            close()
        }
    }

    fun attach(uri: Uri) {
        attachmentError = null
        viewModelScope.launchCatching(onError = { attachmentError = AttachmentError.FAILED }) {
            val chosen = outgoingFiles.describe(uri)
            if ((chosen.size ?: 0) > VltbFile.MAX_CONTENT_BYTES) attachmentError = AttachmentError.TOO_LARGE
            else attachment = chosen
        }
    }

    fun removeAttachment() {
        attachment = null
        attachmentError = null
    }

    /** A failure returns to the form with what was already chosen. */
    fun encryptFile() {
        val contactId = selectedContactId ?: return
        val file = attachment ?: return
        val previous = uiState as? CryptoPanelUiState.Unlocked ?: return
        uiState = CryptoPanelUiState.EncryptingFile
        attachmentError = null
        job?.cancel()
        job = viewModelScope.launchCatching(onError = { e ->
            attachmentError = if (e is FileTooLargeException) AttachmentError.TOO_LARGE else AttachmentError.FAILED
            uiState = previous
        }) {
            val key = FileCipher.newKey()
            try {
                val envelope = controller.encryptEnvelope(contactId, key, file, highKey.value)
                _fileToShare.value = outgoingFiles.encrypt(file, key, envelope)
            } finally {
                key.fill(0)
            }
        }
    }

    /** A failure does not remove the message from the screen: it could not be opened again. */
    fun saveToVault(contact: Contact, plaintext: String) {
        if (saveState == SaveState.SAVING || saveState == SaveState.SAVED) return
        saveState = SaveState.SAVING
        viewModelScope.launchCatching(onError = { saveState = SaveState.FAILED }) {
            controller.saveToVault(contact, plaintext, highKey.value)
            saveState = SaveState.SAVED
        }
    }

    fun reply(contact: Contact) {
        controller.onReply()
        selectedContactId = contact.id
        contactLocked = true
        uiState = CryptoPanelUiState.Unlocked(CryptoPanelState.Init())
    }

    fun exitMessage() {
        controller.onExit()
        close()
    }

    fun retry() {
        uiState = CryptoPanelUiState.Loading
        launchWork { resolveState() }
    }

    fun close() {
        _closed.value = true
    }

    private fun launchWork(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        job = viewModelScope.launchCatching(
            onError = { e ->
                uiState = CryptoPanelUiState.Error(e.userMessage())
            },
            block = block
        )
    }

    override fun onCleared() {
        forgetContent()
        // Low/Medium: the session stays alive with the keyboard's background period.
        if (session.sessionVault.isSessionActive.value) session.sessionGuard.enterImeBackgroundContext()
        else session.sessionGuard.cancel()
        // High: nothing locks when the panel closes. If another app is already in use, the data belongs to its session.
        if (!session.sessionVault.isSessionActive.value && session.sessionVault.isHost(hostPackage)) {
            session.mainDataController.clear()
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val context = checkNotNull(this[APPLICATION_KEY])
                val session = context.sessionComponents
                CryptoPanelViewModel(
                    session,
                    CryptoPanelController(session.secureDataAccess, SystemClipboardAccess(context)),
                    CryptoPanel.pendingInsertion,
                    OutgoingFiles(context)
                )
            }
        }
    }
}
