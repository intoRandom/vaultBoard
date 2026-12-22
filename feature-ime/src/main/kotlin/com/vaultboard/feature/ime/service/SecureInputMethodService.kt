// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/SecureInputMethodService.kt

package com.vaultboard.feature.ime.service

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coreui.theme.VaultBoardTheme
import com.vaultboard.feature.ime.clipboard.ClipboardHistory
import com.vaultboard.feature.ime.clipboard.SystemClipboardAccess
import com.vaultboard.feature.ime.clipboard.SystemClipboardWatcher
import com.vaultboard.feature.ime.cryptopanel.CryptoPanelController
import com.vaultboard.feature.ime.cryptopanel.CryptoPanelHost
import com.vaultboard.feature.ime.cryptopanel.CryptoPanelStateHolder
import com.vaultboard.feature.ime.input.InputConnectionTextInserter
import com.vaultboard.feature.ime.keyboard.ClipboardPanelData
import com.vaultboard.feature.ime.keyboard.KeyboardActions
import com.vaultboard.feature.ime.keyboard.KeyboardInputConnection
import com.vaultboard.feature.ime.keyboard.KeyboardMode
import com.vaultboard.feature.ime.keyboard.KeyboardOverlay
import com.vaultboard.feature.ime.keyboard.KeyboardView
import com.vaultboard.feature.ime.keyboard.PanelDisplay
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * IME: ciclo de vida del teclado y cableado. El estado del panel cripto vive en
 * [CryptoPanelStateHolder]; el teclado (KeyboardView) no conoce el panel, solo recibe un overlay.
 */
class SecureInputMethodService : InputMethodService() {

    private val owners = ComposeIMEOwners()
    // Red de seguridad: un fallo no previsto no cierra el teclado ni cancela el resto del trabajo.
    // Solo se registra el tipo: el mensaje de la excepción podría contener datos del usuario.
    private val serviceScope =
            CoroutineScope(
                    SupervisorJob() +
                            Dispatchers.Main +
                            CoroutineExceptionHandler { _, e -> Log.e("vaultBoard", "IME: ${e.javaClass.name}") }
            )

    private val clipboardHistory = ClipboardHistory()
    private var clipboardCurrentValueState by mutableStateOf<String?>(null)
    private lateinit var clipboardWatcher: SystemClipboardWatcher

    private var panelDisplayState by mutableStateOf(PanelDisplay.KEYBOARD)
    private var keyboardModeState by mutableStateOf(KeyboardMode.LETTERS)
    private var resetSignalState by mutableStateOf(0)

    private lateinit var session: SessionComponents
    private lateinit var cryptoPanel: CryptoPanelStateHolder

    private val hostConnection =
            object : KeyboardInputConnection {
                override fun commitText(text: String) {
                    currentInputConnection?.commitText(text, 1)
                }

                override fun deleteBackward() {
                    currentInputConnection?.deleteSurroundingText(1, 0)
                }

                override fun sendEnter() {
                    currentInputConnection?.sendKeyEvent(
                            KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
                    )
                    currentInputConnection?.sendKeyEvent(
                            KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
                    )
                }
            }

    private val keyboardActions =
            KeyboardActions(
                    onOpenCryptoPanel = { cryptoPanel.toggle() },
                    onOpenClipboard = {
                        panelDisplayState =
                                if (panelDisplayState == PanelDisplay.CLIPBOARD) PanelDisplay.KEYBOARD
                                else PanelDisplay.CLIPBOARD
                    },
                    onOpenMainApp = { launchMainApp() },
                    onMoveCursor = { delta -> moveCursor(delta) }
            )

    override fun onCreate() {
        super.onCreate()
        owners.onCreate()
        session = sessionComponents
        cryptoPanel =
                CryptoPanelStateHolder(
                        sessionVault = session.sessionVault,
                        sessionGuard = session.sessionGuard,
                        mainDataController = session.mainDataController,
                        entryController = session.newEntryController(),
                        controller =
                                CryptoPanelController(
                                        dataAccess = session.secureDataAccess,
                                        clipboard = SystemClipboardAccess(applicationContext),
                                        textInserter = InputConnectionTextInserter(this)
                                ),
                        scope = serviceScope,
                        onNeedsSetup = { launchMainApp() },
                        onFinished = { panelDisplayState = PanelDisplay.KEYBOARD }
                )
        clipboardWatcher =
                SystemClipboardWatcher(
                        context = this,
                        history = clipboardHistory,
                        onCurrentValueChanged = { clipboardCurrentValueState = it }
                )
    }

    override fun onCreateInputView(): View {
        val composeView = ComposeView(this)

        window?.window?.decorView?.let { owners.attachTo(it) }
        owners.attachTo(composeView)
        owners.onStart()

        composeView.setContent {
            VaultBoardTheme {
                // targetSdk 35+: la ventana del IME también es edge-to-edge; sin este padding la
                // última fila queda bajo la barra de navegación.
                Box(modifier = Modifier.navigationBarsPadding()) {
                    KeyboardView(
                            connection = hostConnection,
                            mode = keyboardModeState,
                            resetSignal = resetSignalState,
                            panelDisplay = panelDisplayState,
                            actions = keyboardActions,
                            clipboard =
                                    ClipboardPanelData(
                                            currentValue = clipboardCurrentValueState,
                                            historyEntries = clipboardHistory.entries,
                                            onEntrySelected = { panelDisplayState = PanelDisplay.KEYBOARD }
                                    ),
                            overlay =
                                    if (cryptoPanel.isOpen) {
                                        KeyboardOverlay(cryptoPanel.inputTarget) { CryptoPanelHost(cryptoPanel) }
                                    } else {
                                        null
                                    }
                    )
                }
            }
        }
        return composeView
    }

    /** Sin referencia a la Activity concreta: el IME abre el launcher de su propio paquete. */
    private fun launchMainApp() {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        keyboardModeState = resolveInitialMode(info)
        resetSignalState++
        clipboardWatcher.start()

        val packageName = info?.packageName
        if (packageName != null) {
            val displaced = session.sessionVault.registerHost(packageName)
            if (displaced) {
                cryptoPanel.resetForNewHost()
                panelDisplayState = PanelDisplay.KEYBOARD
            }
        }
    }

    /**
     * Doc: back gesture should close only the crypto panel if it's open, never hide the whole
     * keyboard in that case. If the panel is already closed, fall through to default behavior
     * (hide the keyboard).
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && cryptoPanel.isOpen) {
            cryptoPanel.close()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        owners.onStop()
        clipboardWatcher.stop()

        // Doc: don't reset defaults while a crypto auth round-trip (biometric prompt) is in
        // flight — that transient hide/show of the keyboard is not the user closing it.
        if (!cryptoPanel.authInFlight) {
            panelDisplayState = PanelDisplay.KEYBOARD
            cryptoPanel.close()
        }

        if (session.sessionVault.isSessionActive.value) {
            session.sessionGuard.enterImeBackgroundContext()
        }
    }

    override fun onDestroy() {
        clipboardWatcher.stop()
        serviceScope.cancel()
        owners.onDestroy()
        super.onDestroy()
    }

    private fun resolveInitialMode(info: EditorInfo?): KeyboardMode {
        val inputClass = info?.inputType?.and(EditorInfo.TYPE_MASK_CLASS)
        return when (inputClass) {
            EditorInfo.TYPE_CLASS_NUMBER, EditorInfo.TYPE_CLASS_PHONE -> KeyboardMode.NUMBERS
            else -> KeyboardMode.LETTERS
        }
    }

    private fun moveCursor(deltaChars: Int) {
        val connection = currentInputConnection ?: return
        val extracted = connection.getExtractedText(ExtractedTextRequest(), 0)
        val currentPos = extracted?.selectionStart ?: return
        val newPos = (currentPos + deltaChars).coerceAtLeast(0)
        connection.setSelection(newPos, newPos)
    }
}
