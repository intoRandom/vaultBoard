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
 * Teclado de vaultBoard: LatinIME (módulo keyboard-latin) más el cableado propio. El panel cripto
 * es una pantalla aparte: aquí solo se abre ([CryptoPanel.open]) y se inserta su resultado al
 * volver a la app de origen.
 *
 * El nombre de la clase no debe cambiar: Android lo guarda como teclado activado por el usuario.
 */
class SecureInputMethodService : LatinIME() {

    // Red de seguridad: un fallo no previsto no cierra el teclado ni cancela el resto del trabajo.
    // Solo se registra el tipo: el mensaje de la excepción podría contener datos del usuario.
    private val serviceScope =
        CoroutineScope(
            SupervisorJob() +
                Dispatchers.Main +
                CoroutineExceptionHandler { _, e -> Log.e("vaultBoard", "IME: ${e.javaClass.name}") }
        )

    private lateinit var session: SessionComponents

    /** Paquete dueño del campo activo. */
    private var editorPackage: String? = null
    private val inOwnUi: Boolean
        get() = editorPackage == packageName
    private var passwordField = false
    private var strictCapture: Boolean? = null

    private var panelKey: View? = null
    private var pasteEncryptedKey: View? = null

    private var insertionJob: Job? = null
    /** Enviado a un campo que no permite comprobarlo: repetirlo solo podría duplicarlo. */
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
        // Al ocultarse ya lo olvida. En otra app sigue haciendo falta: se está escribiendo ahí.
        serviceScope.launch { session.sessionVault.invalidations.collect { if (inOwnUi) forgetTypedText() } }
    }

    /** LatinIME recrea la vista al cambiar de tema: los botones se añaden cada vez. */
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
     * Inserta el texto cifrado y solo lo descarta si consta que llegó: commitText puede devolver
     * true aunque el campo ya no exista. Si no llegó, el botón de pegar sigue visible.
     */
    private fun insert(pending: PendingInsertion.Pending) {
        if (insertionJob?.isActive == true) return
        val connection = currentInputConnection ?: return
        insertionJob = serviceScope.launch {
            val tail = pending.text.takeLast(INSERTION_CHECK_CHARS)
            val textInField = withContext(Dispatchers.IO) { // lectura síncrona contra la otra app
                // LatinIME escribe la palabra en curso como provisional: sin esto, la reemplazaría.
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

    /** La app puede recuperar el campo sin mostrar el teclado: basta con que haya conexión. */
    override fun onStartInput(editorInfo: EditorInfo?, restarting: Boolean) {
        // Texto que ya había en el campo: LatinIME no lo usa, y lo conservaría con el teclado dibujado.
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
        updateCaptureBlock() // antes de mostrar nada
        super.onStartInputView(editorInfo, restarting)

        // Las pantallas propias no son un host: si lo fueran, escribir en el panel invalidaría la
        // sesión abierta para la app de mensajería.
        val host = editorPackage
        if (host != null && !inOwnUi) session.onKeyboardShownIn(host)
        updateStripKeys()
        tryAutoInsert(editorInfo)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        // Con el panel o la Main App en pantalla, el timer lo gobiernan ellos.
        if (!inOwnUi && !CryptoPanel.isOpen) session.onKeyboardHiddenIn(editorPackage)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
