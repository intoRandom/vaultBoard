// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/cryptopanel/CryptoPanelStateHolder.kt

package com.vaultboard.feature.ime.cryptopanel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coresession.auth.AppEntryDecision
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockResult
import com.vaultboard.coresession.vault.SessionGuard
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.feature.ime.keyboard.KeyboardInputConnection
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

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

    private var job: Job? = null

    val contacts: List<ContactSummary>
        get() = mainDataController.data.value.contacts

    /** Botón cripto del teclado: abre (resolviendo la entrada) o cierra el panel. */
    fun toggle() {
        if (isOpen) {
            close()
            return
        }
        if (sessionVault.isSessionActive.value) {
            isOpen = true
            uiState = CryptoPanelUiState.Loading
            sessionGuard.enterForegroundContext()
            launchWork {
                uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(null))
            }
            return
        }

        launchWork {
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
        authInFlight = false
    }

    fun onAuthReady(result: AuthBlockResult.Ready) {
        val currentLevel = level ?: return
        passphrase = ""

        isOpen = true // el prompt biométrico pudo haber ocultado el teclado
        uiState = CryptoPanelUiState.Loading
        launchWork {
            try {
                val cipher = result.authenticatedCipher ?: error("No authenticated cipher")
                val innerWrapped = result.currentInnerWrapped ?: error("No wrapped key material")
                val freshKey = entryController.completeUnlock(currentLevel, cipher, innerWrapped)
                try {
                    entryController.syncLevelAndLoadMainData(mainDataController, freshKey)
                    uiState = CryptoPanelUiState.Unlocked(controller.inspectClipboard(freshKey))
                } finally {
                    freshKey?.fill(0)
                }
            } finally {
                authInFlight = false
            }
        }
    }

    fun onAuthError(message: String) {
        uiState = CryptoPanelUiState.Error(message)
    }

    /** Con sesión viva (o sin nivel resuelto) vuelve a empezar; si no, pide autenticación otra vez. */
    fun retry() {
        val currentLevel = level
        if (currentLevel == null || sessionVault.isSessionActive.value) {
            close()
            toggle()
        } else {
            beginAuth(currentLevel)
        }
    }

    fun encryptAndSend(contactId: Long, plaintext: String) {
        // Un segundo toque mientras se cifra enviaría el mensaje dos veces.
        if (uiState !is CryptoPanelUiState.Unlocked) return
        uiState = CryptoPanelUiState.Loading
        launchWork {
            controller.onEncryptAndSend(contactId, plaintext, freshDbKeyForHigh = null)
            messageInput = ""
            presetContactId = null
            isOpen = false
            onFinished()
        }
    }

    /**
     * Única vía para lanzar trabajo del panel: un fallo se muestra en el panel (nunca cierra el
     * teclado) y un cambio de host cancela lo que estuviera en curso.
     */
    private fun launchWork(block: suspend CoroutineScope.() -> Unit) {
        job?.cancel()
        job = scope.launchCatching(
            onError = { e ->
                isOpen = true
                uiState = CryptoPanelUiState.Error(
                    // La passphrase ya se validó en SecurityAuthBlock: aquí solo puede fallar el mensaje.
                    if (e is AEADBadTagException) "No se pudo descifrar el mensaje" else e.message ?: "Unknown error"
                )
            },
            block = block
        )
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
        job?.cancel()
        authInFlight = false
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
        override fun sendEnter() {
            // Una passphrase nunca lleva saltos de línea.
            if (uiState !is CryptoPanelUiState.Idle) edit { it + "\n" }
        }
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
