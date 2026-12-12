// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/cryptopanel/CryptoPanelStateHolder.kt

package com.securekeyboard.feature.ime.cryptopanel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.ContactSummary
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coresession.auth.AppEntryDecision
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coresession.ui.AuthBlockResult
import com.securekeyboard.coresession.vault.SessionGuard
import com.securekeyboard.coresession.vault.SessionVault
import com.securekeyboard.feature.ime.keyboard.KeyboardInputConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Qué muestra el panel cripto (definitions.md §5.2). */
sealed class CryptoPanelUiState {
    object Idle : CryptoPanelUiState()
    object Loading : CryptoPanelUiState()
    data class Unlocked(val panelState: CryptoPanelState) : CryptoPanelUiState()
    data class Error(val message: String) : CryptoPanelUiState()
}

/**
 * Estado y acciones del panel cripto. Vive en el Service (no en los composables) porque el
 * ComposeView puede recrearse mientras el prompt biométrico está en pantalla (definitions.md §5.5).
 *
 * El teclado no conoce este tipo: el Service le pasa un KeyboardOverlay con [inputTarget] (a dónde
 * van las teclas mientras el panel está abierto) y el contenido a mostrar encima.
 */
class CryptoPanelStateHolder(
    private val sessionVault: SessionVault,
    private val sessionGuard: SessionGuard,
    private val mainDataController: MainDataController,
    val entryController: EntryController,
    private val controller: CryptoPanelController,
    private val scope: CoroutineScope,
    /** Primera vez sin configurar: el wizard vive en la Main App. */
    private val onNeedsSetup: () -> Unit,
    /** El panel se cerró por envío o salida: el teclado vuelve a su vista por defecto. */
    private val onFinished: () -> Unit
) {
    var isOpen by mutableStateOf(false)
        private set
    var level by mutableStateOf<SecurityLevel?>(null)
        private set
    var uiState by mutableStateOf<CryptoPanelUiState>(CryptoPanelUiState.Idle)
        private set
    var passphrase by mutableStateOf("")
    var messageInput by mutableStateOf("")
    var presetContactId by mutableStateOf<Long?>(null)
        private set

    /** Hay un prompt biométrico en curso: su hide/show transitorio del teclado no cierra el panel. */
    var authInFlight by mutableStateOf(false)
        private set

    val contacts: List<ContactSummary>
        get() = mainDataController.data.value.contacts

    /** Botón cripto del teclado: abre (resolviendo la entrada) o cierra el panel. */
    fun toggle() {
        if (isOpen) {
            isOpen = false
            return
        }
        if (sessionVault.isSessionActive.value) {
            isOpen = true
            uiState = CryptoPanelUiState.Loading
            sessionGuard.enterForegroundContext()
            scope.launch {
                uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(null))
            }
            return
        }

        scope.launch {
            when (val decision = entryController.evaluateEntry()) {
                is AppEntryDecision.NeedsWizard -> onNeedsSetup()
                is AppEntryDecision.NeedsPassphrase -> beginAuth(decision.level)
                is AppEntryDecision.ReadyForBiometricGate -> beginAuth(decision.level)
            }
        }
    }

    private fun beginAuth(securityLevel: SecurityLevel) {
        level = securityLevel
        uiState = CryptoPanelUiState.Idle
        isOpen = true
        authInFlight = true
        sessionGuard.enterForegroundContext()
    }

    fun close() {
        isOpen = false
    }

    fun onAuthReady(result: AuthBlockResult.Ready) {
        val currentLevel = level ?: return
        passphrase = ""

        scope.launch {
            try {
                val cipher = result.authenticatedCipher ?: error("No authenticated cipher")
                val innerWrapped = result.currentInnerWrapped ?: error("No wrapped key material")
                uiState = CryptoPanelUiState.Loading
                val freshKey = entryController.completeUnlock(currentLevel, cipher, innerWrapped)
                try {
                    entryController.syncLevelAndLoadMainData(mainDataController, freshKey)
                    uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(freshKey))
                } finally {
                    freshKey?.fill(0)
                }
                isOpen = true
            } catch (e: javax.crypto.AEADBadTagException) {
                uiState = CryptoPanelUiState.Error("Incorrect passphrase")
            } catch (e: Exception) {
                uiState = CryptoPanelUiState.Error(e.message ?: "Unknown error")
            }
            authInFlight = false
        }
    }

    fun onAuthError(message: String) {
        uiState = CryptoPanelUiState.Error(message)
    }

    fun retry() {
        uiState = CryptoPanelUiState.Idle
    }

    fun encryptAndSend(contactId: Long, plaintext: String) {
        scope.launch {
            try {
                controller.onEncryptAndSend(contactId, plaintext, freshDbKeyForHigh = null)
                messageInput = ""
                presetContactId = null
                isOpen = false
                onFinished()
            } catch (e: Exception) {
                uiState = CryptoPanelUiState.Error(e.message ?: "Unknown error")
            }
        }
    }

    fun reply(contact: Contact) {
        controller.onReply()
        presetContactId = contact.id
        uiState = CryptoPanelUiState.Unlocked(CryptoPanelState.Init(CryptoPanelState.WarningType.NONE))
    }

    fun exit() {
        controller.onExit()
        isOpen = false
        onFinished()
    }

    /** Otra app tomó el foco (cambio de host): se descarta todo lo del panel. */
    fun resetForNewHost() {
        uiState = CryptoPanelUiState.Idle
        level = null
        isOpen = false
        passphrase = ""
    }

    /**
     * InputTarget del panel: mientras está abierto, las teclas físicas y el clipboard propio van
     * al campo activo del panel (passphrase o mensaje), nunca al input del host. Si no hay campo
     * editable, se ignoran. Enter inserta salto de línea; nunca envía.
     */
    val inputTarget: KeyboardInputConnection = object : KeyboardInputConnection {
        override fun commitText(text: String) = edit { it + text }
        override fun deleteBackward() = edit { it.dropLast(1) }
        override fun sendEnter() = edit { it + "\n" }
    }

    private fun edit(change: (String) -> String) {
        when (val state = uiState) {
            is CryptoPanelUiState.Idle -> passphrase = change(passphrase)
            is CryptoPanelUiState.Unlocked ->
                if (state.panelState is CryptoPanelState.Init) messageInput = change(messageInput)
            else -> Unit
        }
    }
}
