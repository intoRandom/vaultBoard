// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/SecureInputMethodService.kt

package com.vaultboard.feature.ime.service

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.lifecycle.blockCaptures
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coreui.theme.VaultBoardTheme
import com.vaultboard.feature.cryptopanel.CryptoPanel
import com.vaultboard.feature.cryptopanel.PendingInsertion
import com.vaultboard.feature.ime.clipboard.ClipboardHistory
import com.vaultboard.feature.ime.clipboard.SystemClipboardWatcher
import com.vaultboard.feature.ime.keyboard.ClipboardPanelData
import com.vaultboard.feature.ime.keyboard.KeyboardActions
import com.vaultboard.feature.ime.keyboard.KeyboardInputConnection
import com.vaultboard.feature.ime.keyboard.KeyboardMode
import com.vaultboard.feature.ime.keyboard.KeyboardView
import com.vaultboard.feature.ime.keyboard.PanelDisplay
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val INSERTION_CHECK_CHARS = 64

/**
 * IME: ciclo de vida del teclado y cableado. El panel cripto es una pantalla aparte: aquí solo se
 * abre ([CryptoPanel.open]) y se inserta su resultado al volver a la app de origen.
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

    /** Paquete dueño del campo activo. */
    private var editorPackage by mutableStateOf<String?>(null)
    private val inOwnUi: Boolean
        get() = editorPackage == packageName
    private var passwordField by mutableStateOf(false)
    private var insertionJob: Job? = null
    /** Enviado a un campo que no permite comprobarlo: repetirlo solo podría duplicarlo. */
    private var unverifiedInsertion: PendingInsertion.Pending? = null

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

    override fun onCreate() {
        super.onCreate()
        owners.onCreate()
        session = sessionComponents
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
            val pending by CryptoPanel.pendingInsertion.pending.collectAsState()
            val strictCapture by session.privacySettings.strictKeyboardCapture
                    .collectAsState(initial = null)
            val blockCaptures =
                    CapturePolicy.shouldBlock(
                            strict = strictCapture,
                            inOwnUi = inOwnUi,
                            passwordField = passwordField,
                            clipboardOpen = panelDisplayState == PanelDisplay.CLIPBOARD
                    )
            SideEffect { window?.window?.blockCaptures(blockCaptures) }
            VaultBoardTheme {
                // targetSdk 35+: la ventana del IME también es edge-to-edge; sin este padding la
                // última fila queda bajo la barra de navegación.
                Box(modifier = Modifier.navigationBarsPadding()) {
                    KeyboardView(
                            connection = hostConnection,
                            mode = keyboardModeState,
                            resetSignal = resetSignalState,
                            panelDisplay = panelDisplayState,
                            actions = keyboardActions(pending),
                            clipboard =
                                    ClipboardPanelData(
                                            currentValue = clipboardCurrentValueState,
                                            historyEntries = clipboardHistory.entries,
                                            onEntrySelected = { panelDisplayState = PanelDisplay.KEYBOARD }
                                    )
                    )
                }
            }
        }
        return composeView
    }

    private fun keyboardActions(pending: PendingInsertion.Pending?) =
            KeyboardActions(
                    onOpenCryptoPanel = if (inOwnUi) null else ::openCryptoPanel,
                    onOpenClipboard = {
                        panelDisplayState =
                                if (panelDisplayState == PanelDisplay.CLIPBOARD) PanelDisplay.KEYBOARD
                                else PanelDisplay.CLIPBOARD
                    },
                    onOpenMainApp = if (inOwnUi) null else ::launchMainApp,
                    onPasteEncrypted =
                            pending?.takeIf { it.hostPackage == editorPackage }?.let { { insert(it) } },
                    onMoveCursor = { delta -> moveCursor(delta) }
            )

    /**
     * Inserta el texto cifrado y solo lo descarta si consta que llegó: commitText puede devolver
     * true aunque el campo ya no exista. Si no llegó, el botón de pegar sigue visible.
     */
    private fun insert(pending: PendingInsertion.Pending) {
        if (insertionJob?.isActive == true) return
        val connection = currentInputConnection ?: return
        insertionJob =
                serviceScope.launch {
                    val tail = pending.text.takeLast(INSERTION_CHECK_CHARS)
                    val textInField =
                            withContext(Dispatchers.IO) { // lectura síncrona contra la otra app
                                if (!connection.commitText(pending.text, 1)) return@withContext ""
                                connection.getTextBeforeCursor(tail.length, 0)?.toString()
                            }
                    when (textInField) {
                        tail -> CryptoPanel.pendingInsertion.clear(pending)
                        null -> unverifiedInsertion = pending
                    }
                }
    }

    private fun tryAutoInsert(info: EditorInfo?) {
        if (info == null || info.inputType == InputType.TYPE_NULL) return
        CryptoPanel.pendingInsertion.forAutoInsertion(info.packageName)
                ?.takeIf { it != unverifiedInsertion }
                ?.let(::insert)
    }

    /** La app puede recuperar el campo sin mostrar el teclado: basta con que haya conexión. */
    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        tryAutoInsert(attribute)
    }

    private fun openCryptoPanel() {
        editorPackage?.let { CryptoPanel.open(this, it) }
    }

    /** Sin referencia a la Activity concreta: el IME abre el launcher de su propio paquete. */
    private fun launchMainApp() {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        owners.onStart() // la vista se reutiliza tras onFinishInputView, que la dejó detenida
        keyboardModeState = resolveInitialMode(info)
        resetSignalState++
        clipboardWatcher.start()

        editorPackage = info?.packageName
        passwordField = CapturePolicy.isPasswordField(info?.inputType ?: InputType.TYPE_NULL)
        // Las pantallas propias no son un host: si lo fueran, escribir en el panel invalidaría la
        // sesión abierta para la app de mensajería.
        val host = editorPackage
        if (host != null && !inOwnUi && session.sessionVault.registerHost(host)) {
            panelDisplayState = PanelDisplay.KEYBOARD
        }
        tryAutoInsert(info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        owners.onStop()
        clipboardWatcher.stop()

        panelDisplayState = PanelDisplay.KEYBOARD

        // Con el panel o la Main App en pantalla, el timer lo gobiernan ellos.
        if (!inOwnUi && !CryptoPanel.isOpen && session.sessionVault.isSessionActive.value) {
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
