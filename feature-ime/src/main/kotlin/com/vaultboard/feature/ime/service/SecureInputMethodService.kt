// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/service/SecureInputMethodService.kt

package com.vaultboard.feature.ime.service

import android.text.InputType
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import com.android.inputmethod.latin.LatinIME
import com.vaultboard.corei18n.R as Strings
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.lifecycle.blockCaptures
import com.vaultboard.coreui.components.restrictToAccessibilityTools
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.feature.cryptopanel.CryptoPanel
import com.vaultboard.feature.cryptopanel.PendingInsertion
import com.vaultboard.feature.ime.R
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
 * vaultBoard's keyboard: LatinIME (keyboard-latin module) plus our own wiring. The crypto panel is a
 * separate screen: here it is only opened ([CryptoPanel.open]) and its result inserted when returning
 * to the source app.
 *
 * The class name must not change: Android stores it as the keyboard the user enabled.
 */
class SecureInputMethodService : LatinIME() {

    // Safety net: an unexpected failure does not close the keyboard or cancel the rest of the work.
    // Only the type is logged: the exception message could contain user data.
    private val serviceScope =
        CoroutineScope(
            SupervisorJob() +
                Dispatchers.Main +
                CoroutineExceptionHandler { _, e -> Log.e("vaultBoard", "IME: ${e.javaClass.name}") }
        )

    private lateinit var session: SessionComponents

    /** Package that owns the active field. */
    private var editorPackage: String? = null
    private val inOwnUi: Boolean
        get() = editorPackage == packageName
    private var passwordField = false
    private var strictCapture: Boolean? = null

    private var panelKey: View? = null
    private var pasteEncryptedKey: View? = null

    private var insertionJob: Job? = null
    /** Sent to a field that does not allow checking it: repeating it could only duplicate it. */
    private var unverifiedInsertion: PendingInsertion.Pending? = null

    override fun onCreate() {
        super.onCreate()
        session = sessionComponents
        serviceScope.launch {
            session.privacySettings.strictKeyboardCapture.collect {
                strictCapture = it
                updateCaptureBlock()
            }
        }
        serviceScope.launch { CryptoPanel.pendingInsertion.pending.collect { updateStripKeys() } }
        // It already forgets it when hidden. In another app it is still needed: the user is typing there.
        serviceScope.launch { session.sessionVault.invalidations.collect { if (inOwnUi) forgetTypedText() } }
    }

    /** LatinIME recreates the view when the theme changes: the buttons are added every time. */
    override fun setInputView(view: View) {
        super.setInputView(view)
        val strip = suggestionStripView ?: return
        pasteEncryptedKey =
            strip.addHostKey(R.drawable.ic_paste_encrypted, getString(Strings.string.keyboard_paste_encrypted)) {
                CryptoPanel.pendingInsertion.forHost(editorPackage)?.let(::insert)
            }
        panelKey = strip.addHostKey(R.drawable.ic_crypto_panel, getString(Strings.string.keyboard_open_panel)) {
            openCryptoPanel()
        }
        updateStripKeys()
    }

    private fun updateStripKeys() {
        val strip = suggestionStripView ?: return
        val keys = StripKeys.resolve(
            editorPackage, packageName, CryptoPanel.pendingInsertion.pending.value,
            ownStep = session.isOwnStep(editorPackage)
        )
        panelKey?.let { strip.setHostKeyVisible(it, keys.panel) }
        pasteEncryptedKey?.let { strip.setHostKeyVisible(it, keys.pasteEncrypted) }
    }

    private fun updateCaptureBlock() {
        window?.window?.decorView?.restrictToAccessibilityTools(inOwnUi || passwordField)
        window?.window?.blockCaptures(
            CapturePolicy.shouldBlock(strict = strictCapture, inOwnUi = inOwnUi, passwordField = passwordField)
        )
    }

    /**
     * Inserts the encrypted text and only discards it if it is known to have arrived: commitText may return
     * true even if the field no longer exists. If it did not arrive, the paste button stays visible.
     */
    private fun insert(pending: PendingInsertion.Pending) {
        if (insertionJob?.isActive == true) return
        val connection = currentInputConnection ?: return
        insertionJob = serviceScope.launch {
            val tail = pending.text.takeLast(INSERTION_CHECK_CHARS)
            val textInField = withContext(Dispatchers.IO) { // synchronous read against the other app
                // LatinIME writes the current word as provisional: without this, it would be replaced.
                connection.finishComposingText()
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

    /** The app may get the field back without showing the keyboard: having a connection is enough. */
    override fun onStartInput(editorInfo: EditorInfo?, restarting: Boolean) {
        // Text already in the field: LatinIME does not use it, and would keep it while the keyboard is drawn.
        editorInfo?.setInitialSurroundingText("")
        super.onStartInput(editorInfo, restarting)
        tryAutoInsert(editorInfo)
    }

    private fun openCryptoPanel() {
        editorPackage?.let { CryptoPanel.open(this, it) }
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        editorPackage = editorInfo?.packageName
        passwordField = CapturePolicy.isPasswordField(editorInfo?.inputType ?: InputType.TYPE_NULL)
        updateCaptureBlock() // before showing anything
        super.onStartInputView(editorInfo, restarting)

        // Our own screens are not a host: if they were, typing in the panel would invalidate the
        // session opened for the messaging app.
        val host = editorPackage
        if (host != null && !inOwnUi) session.onKeyboardShownIn(host)
        updateStripKeys()
        tryAutoInsert(editorInfo)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // With the panel or the Main App on screen, they govern the timer.
        if (!inOwnUi && !CryptoPanel.isOpen) session.onKeyboardHiddenIn(editorPackage)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
