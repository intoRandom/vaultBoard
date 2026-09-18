// app/src/main/kotlin/com/securekeyboard/app/ime/SecureInputMethodService.kt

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
import com.securekeyboard.app.session.AppEntryDecision
import com.securekeyboard.app.session.BiometricGateActivity
import com.securekeyboard.app.session.BiometricGateChannel
import com.securekeyboard.app.session.BiometricUnlockOutcome
import com.securekeyboard.app.session.EntryController
import com.securekeyboard.app.session.SecureKeyboardApplication
import com.securekeyboard.app.session.SecurityLevel
import com.securekeyboard.app.session.SessionGuard
import com.securekeyboard.app.session.SessionVault
import com.securekeyboard.app.session.MainActivity
import com.securekeyboard.app.ui.theme.SecureKeyboardTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.securekeyboard.app.session.MainDataController
import com.securekeyboard.app.ui.components.AuthBlockResult
import com.securekeyboard.corestorage.entities.ContactEntity

/** Drives CryptoPanelHost's display — owned by the Service, survives ComposeView recreation. */
sealed class CryptoPanelUiState {
    object Idle : CryptoPanelUiState()
    object Loading : CryptoPanelUiState()
    data class Unlocked(val panelState: com.securekeyboard.app.panel.CryptoPanelState) : CryptoPanelUiState()
    data class Error(val message: String) : CryptoPanelUiState()
}

class SecureInputMethodService : InputMethodService() {

    private val owners = ComposeIMEOwners()
    private val clipboardHistory = ClipboardHistory()
    private var clipboardCurrentValueState by mutableStateOf<String?>(null)
    private lateinit var clipboardWatcher: SystemClipboardWatcher
    private var panelDisplayState by mutableStateOf(PanelDisplay.KEYBOARD)
	private var showCryptoState by mutableStateOf(false)
    private var cryptoPassphraseState by mutableStateOf("")
	private var authInFlightState by mutableStateOf(false)
    private var resetSignalState by mutableStateOf(0)
    private val serviceScope = CoroutineScope(Dispatchers.Main)

    private lateinit var sessionVault: SessionVault
    private lateinit var sessionGuard: SessionGuard
    private lateinit var entryController: EntryController
    private lateinit var mainDataController: MainDataController
    private lateinit var cryptoPanelController: com.securekeyboard.app.panel.CryptoPanelController

    private var cryptoLevelState by mutableStateOf<SecurityLevel?>(null)
    private var cryptoUiState by
            mutableStateOf<CryptoPanelUiState>(CryptoPanelUiState.Idle)

	private var cryptoMessageInputState by mutableStateOf("")
	private var composingPresetContactId by mutableStateOf<Long?>(null)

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
        val app = applicationContext as SecureKeyboardApplication
        sessionVault = app.sessionVault
        sessionGuard = app.sessionGuard
        mainDataController = app.mainDataController
        entryController = EntryController(applicationContext, sessionVault)
		cryptoPanelController = com.securekeyboard.app.panel.CryptoPanelController(
                context = applicationContext,
                vault = sessionVault,
                clipboard = com.securekeyboard.app.panel.SystemClipboardAccess(applicationContext),
                textInserter = com.securekeyboard.app.panel.InputConnectionTextInserter(this)
        )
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
                        onClipboardEntrySelected = { panelDisplayState = PanelDisplay.KEYBOARD },
                        cryptoLevel = cryptoLevelState,
                        cryptoUiState = cryptoUiState,
                        showCrypto = showCryptoState,
                        cryptoPassphrase = cryptoPassphraseState,
                        onCryptoPassphraseChange = { cryptoPassphraseState = it },
                        cryptoMessageInput = cryptoMessageInputState,
                        onCryptoMessageChange = { cryptoMessageInputState = it },
                        composingPresetContactId = composingPresetContactId,
                        contacts = mainDataController.data.value.contacts,
                        onEncryptAndSend = { contactId, plaintext -> onCryptoEncryptAndSend(contactId, plaintext) },
                        onReply = { contact -> onCryptoReply(contact) },
                        onExit = { onCryptoExit() },
                        entryController = entryController,
                        onCryptoAuthReady = { result -> onAuthReady(result) },
                        onCryptoAuthError = { message -> cryptoUiState = CryptoPanelUiState.Error(message) },
                        onCloseCryptoPanel = { showCryptoState = false },
                        onCryptoRetry = { cryptoUiState = CryptoPanelUiState.Idle },
                        sessionVault = sessionVault
                )
            }
        }
        return composeView
    }

    /**
     * Doc: same entry behavior as Main App. No level_app -> redirect to Main App's wizard.
     * Otherwise resolve the level and show the panel already knowing whether a session is live.
     */
	private fun onCryptoTapped() {
		if (showCryptoState) {
            showCryptoState = false
            return
        }
		if (sessionVault.isSessionActive.value) {
            showCryptoState = true
            cryptoUiState = CryptoPanelUiState.Loading
            sessionGuard.enterForegroundContext()
            serviceScope.launch {
                cryptoUiState = CryptoPanelUiState.Unlocked(cryptoPanelController.inspectClipboard(null))
            }
            return
        }

        serviceScope.launch {
            when (val decision = entryController.evaluateEntry()) {
                is AppEntryDecision.NeedsWizard -> launchMainApp()
                is AppEntryDecision.NeedsPassphrase -> {
                    cryptoLevelState = decision.level
                    cryptoUiState = CryptoPanelUiState.Idle
                    showCryptoState = true
                    authInFlightState = true
                    sessionGuard.enterForegroundContext()
                }
                is AppEntryDecision.ReadyForBiometricGate -> {
                    cryptoLevelState = decision.level
                    cryptoUiState = CryptoPanelUiState.Idle
                    showCryptoState = true
                    authInFlightState = true
                    sessionGuard.enterForegroundContext()
                }
            }
        }
    }

	private fun onAuthReady(result: AuthBlockResult.Ready) {
        val level = cryptoLevelState ?: return
        cryptoPassphraseState = ""

        serviceScope.launch {
            try {
                val cipher = result.authenticatedCipher ?: error("No authenticated cipher")
                val innerWrapped = result.currentInnerWrapped ?: error("No wrapped key material")
				cryptoUiState = CryptoPanelUiState.Loading
                val freshKey = entryController.completeUnlock(level, cipher, innerWrapped)
                try {
                    entryController.syncLevelAndLoadMainData(mainDataController, freshKey)
					cryptoUiState = CryptoPanelUiState.Unlocked(cryptoPanelController.inspectClipboard(freshKey))
                } finally {
                    freshKey?.fill(0)
                }
                showCryptoState = true
            } catch (e: javax.crypto.AEADBadTagException) {
                cryptoUiState = CryptoPanelUiState.Error("Incorrect passphrase")
            } catch (e: Exception) {
                cryptoUiState = CryptoPanelUiState.Error(e.message ?: "Unknown error")
            }
            authInFlightState = false
        }
    }

	private fun onCryptoEncryptAndSend(contactId: Long, plaintext: String) {
        val freshKeyLevel = cryptoLevelState
        serviceScope.launch {
            try {
                cryptoPanelController.onEncryptAndSend(contactId, plaintext, freshDbKeyForHigh = null)
                cryptoMessageInputState = ""
                composingPresetContactId = null
                showCryptoState = false
                panelDisplayState = PanelDisplay.KEYBOARD
            } catch (e: Exception) {
                cryptoUiState = CryptoPanelUiState.Error(e.message ?: "Unknown error")
            }
        }
    }

    private fun onCryptoReply(contact: com.securekeyboard.corestorage.entities.ContactEntity) {
        cryptoPanelController.onReply()
        composingPresetContactId = contact.id
        cryptoUiState = CryptoPanelUiState.Unlocked(
            com.securekeyboard.app.panel.CryptoPanelState.Init(
                com.securekeyboard.app.panel.CryptoPanelState.WarningType.NONE
            )
        )
    }

    private fun onCryptoExit() {
        cryptoPanelController.onExit()
        showCryptoState = false
        panelDisplayState = PanelDisplay.KEYBOARD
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

        val packageName = info?.packageName
        if (packageName != null) {
			val displaced = sessionVault.registerHost(packageName)
            if (displaced) {
                cryptoUiState = CryptoPanelUiState.Idle
                cryptoLevelState = null
                panelDisplayState = PanelDisplay.KEYBOARD
				showCryptoState = false
                cryptoPassphraseState = ""
            }
        }
    }

    /**
    * Doc: back gesture should close only the crypto panel if it's open, never hide the whole
    * keyboard in that case. If the panel is already closed, fall through to default behavior
    * (hide the keyboard).
    */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && showCryptoState) {
            showCryptoState = false
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        owners.onStop()
		//panelDisplayState = PanelDisplay.KEYBOARD
        //showCryptoState = false

		// Doc: don't reset defaults while a crypto auth round-trip (biometric prompt) is in
        // flight — that transient hide/show of the keyboard is not the user closing it.
        if (!authInFlightState) {
            panelDisplayState = PanelDisplay.KEYBOARD
            showCryptoState = false
        }

        if (sessionVault.isSessionActive.value) {
            sessionGuard.enterImeBackgroundContext()
        }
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
