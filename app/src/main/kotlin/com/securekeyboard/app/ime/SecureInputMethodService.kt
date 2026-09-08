// app/src/main/kotlin/com/securekeyboard/app/ime/SecureInputMethodService.kt
// Reemplaza los imports y los dos callbacks TODO

package com.securekeyboard.app.ime

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.securekeyboard.app.panel.ClipboardHistory
import com.securekeyboard.app.panel.SystemClipboardWatcher
import com.securekeyboard.app.session.AppEntryController
import com.securekeyboard.app.session.AppEntryDecision
import com.securekeyboard.app.session.MainActivity
import com.securekeyboard.app.ui.theme.SecureKeyboardTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SecureInputMethodService : InputMethodService() {

    private val owners = ComposeIMEOwners()
    private val clipboardHistory = ClipboardHistory()
    private var clipboardCurrentValueState by mutableStateOf<String?>(null)
    private lateinit var clipboardWatcher: SystemClipboardWatcher
    private var panelDisplayState by mutableStateOf(PanelDisplay.KEYBOARD)
    private var resetSignalState by mutableStateOf(0)
    private val serviceScope = CoroutineScope(Dispatchers.Main)
    private lateinit var entryController: AppEntryController

    private val inputConnectionAdapter =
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
        entryController = AppEntryController(applicationContext)
        clipboardWatcher =
                SystemClipboardWatcher(
                        context = this,
                        history = clipboardHistory,
                        onCurrentValueChanged = { clipboardCurrentValueState = it }
                )
    }

    private var keyboardModeState by mutableStateOf(KeyboardMode.LETTERS)

    override fun onCreateInputView(): View {
        val composeView = ComposeView(this)

        window?.window?.decorView?.let { owners.attachTo(it) }
        owners.attachTo(composeView)
        owners.onStart()

        composeView.setContent {
            SecureKeyboardTheme {
                KeyboardView(
                        resetSignal = resetSignalState,
                        connection = inputConnectionAdapter,
                        onOpenCryptoPanel = { onCryptoTapped() },
                        onOpenClipboard = {
                            panelDisplayState =
                                    if (panelDisplayState == PanelDisplay.CLIPBOARD) {
                                        PanelDisplay.KEYBOARD
                                    } else {
                                        PanelDisplay.CLIPBOARD
                                    }
                        },
                        onOpenMainApp = { launchMainApp() },
                        onMoveCursor = { delta -> moveCursor(delta) },
                        mode = keyboardModeState,
                        panelDisplay = panelDisplayState,
                        clipboardCurrentValue = clipboardCurrentValueState,
                        clipboardHistoryEntries = clipboardHistory.entries,
                        onClipboardEntrySelected = { panelDisplayState = PanelDisplay.KEYBOARD }
                )
            }
        }
        return composeView
    }

    /**
     * Doc: tapping crypto with no level_app configured means fresh install — redirect to Main App's
     * wizard (single wizard, doesn't live in the IME). Panel gate/swap for the existing-level case
     * is a separate pending checkpoint, not implemented here yet.
     */
    private fun onCryptoTapped() {
        serviceScope.launch {
            when (entryController.evaluateEntry()) {
                is AppEntryDecision.NeedsWizard -> launchMainApp()
                else -> {
                    /* TODO: gate biométrico + swap a CryptoPanelView (pendiente) */
                }
            }
        }
    }

    private fun launchMainApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        keyboardModeState = resolveInitialMode(info)
        resetSignalState++
        clipboardWatcher.start()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        owners.onStop()
    }

    override fun onDestroy() {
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
        val extracted =
                connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        val currentPos = extracted?.selectionStart ?: return
        val newPos = (currentPos + deltaChars).coerceAtLeast(0)
        connection.setSelection(newPos, newPos)
    }
}
