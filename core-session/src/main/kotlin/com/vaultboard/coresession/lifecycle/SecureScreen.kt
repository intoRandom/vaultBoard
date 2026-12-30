// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureScreen.kt

package com.vaultboard.coresession.lifecycle

import android.graphics.RenderNode
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.components.restrictToAccessibilityTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Margen para volver a primer plano tras terminar una [LockException]. */
private const val RETURN_MS = 1_000L

/** Tiempo de sobra para que Compose sustituya la pantalla bloqueada. */
private const val REDRAW_MS = 500L

/** Qué hacer cuando una pantalla protegida deja de verse. */
internal enum class LeaveAction {
    KEEP, WAIT_FOR_RETURN, LOCK;

    companion object {
        fun resolve(changingConfiguration: Boolean, lockException: Boolean): LeaveAction = when {
            changingConfiguration -> KEEP
            lockException -> WAIT_FOR_RETURN
            else -> LOCK
        }
    }
}

/** Impide capturas, grabación y transmisión de esta ventana mientras esté visible. */
fun Window.blockCaptures(block: Boolean) {
    setFlags(if (block) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
}

/**
 * Impide que otras apps dibujen sobre esta ventana mientras se ve. El filtro de toques es un
 * respaldo: por sí solo, un filtro de luz azul dejaría la app sin responder y sin explicación.
 */
fun Window.blockOverlays() {
    setHideOverlayWindows(true)
    decorView.filterTouchesWhenObscured = true
}

/**
 * Regla única de ciclo de vida, aplicada por [SecureActivity] (Main App y panel cripto,
 * definitions.md §5.8): ejecuta [onLock] al pasar a segundo plano, salvo con una [LockException]
 * vigente, y bloquea capturas, ventanas superpuestas, autocompletado y lectura por accesibilidad.
 *
 * La rotación y demás cambios de configuración no recrean la actividad: cada una los declara en
 * `android:configChanges` y Compose se redibuja solo, sin perder formularios ni operaciones en curso.
 *
 * Con [Window.blockCaptures], Android tampoco guarda la miniatura de Recientes: la dibuja con el
 * color de fondo del tema. Ese dibujo es del sistema y no admite contenido propio (icono, blur).
 */
internal fun ComponentActivity.installSecureScreen(closePicker: () -> Unit, onLock: (LockReason) -> Unit) {
    /** Bloquear incluye siempre cerrar el selector: si no, quedaría encima de una app ya bloqueada. */
    fun lock(reason: LockReason) {
        closePicker()
        onLock(reason)
    }

    window.blockCaptures(true)
    window.blockOverlays()
    window.decorView.restrictToAccessibilityTools(true)
    // El servicio de autocompletado (p. ej. Google) no ve estos campos ni ofrece guardar la passphrase.
    window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    enableEdgeToEdge()
    // Sin recreación, los iconos de las barras no seguirían un cambio de tema claro/oscuro.
    addOnConfigurationChangedListener { enableEdgeToEdge() }

    lifecycle.addObserver(object : DefaultLifecycleObserver {
        private var waitingForReturn: Job? = null

        /** Tras [RETURN_MS], si el usuario no está aquí, se bloquea como en cualquier salida. */
        private suspend fun lockUnlessReturned() {
            delay(RETURN_MS)
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) lock(LockReason.LEFT_APP)
        }

        init {
            lifecycleScope.launch {
                LockException.revocations.collect { reason ->
                    waitingForReturn?.cancel()
                    lock(reason)
                    // El panel pide el desbloqueo sin cerrarse: no debe quedar abierto si no se vuelve a él.
                    waitingForReturn = lifecycleScope.launch { lockUnlessReturned() }
                }
            }
            // Ya bloqueada (pantalla apagada, inactividad…): lo que devuelva la otra app no cuenta.
            lifecycleScope.launch {
                sessionComponents.sessionVault.invalidations.collect {
                    LockException.end()
                    closePicker()
                    // Main, no inmediato: después de que onStop haya pausado Compose.
                    launch(Dispatchers.Main) { redrawInBackground() }
                }
            }
        }

        override fun onStart(owner: LifecycleOwner) {
            waitingForReturn?.cancel()
            LockException.revokeIfExpired()
        }

        override fun onResume(owner: LifecycleOwner) {
            // Se volvió sin que el selector respondiera. La biometría termina por su cuenta.
            if (LockException.current.value?.reason == LockException.Reason.PICKER) LockException.end()
        }

        override fun onStop(owner: LifecycleOwner) {
            when (LeaveAction.resolve(isChangingConfigurations, LockException.isActive)) {
                LeaveAction.KEEP -> Unit
                LeaveAction.LOCK -> lock(LockReason.LEFT_APP)
                // Si al terminar la excepción el usuario no está aquí, se bloquea igual.
                LeaveAction.WAIT_FOR_RETURN -> waitingForReturn = lifecycleScope.launch {
                    LockException.current.first { it == null }
                    lockUnlessReturned()
                }
            }
        }
    })
}

/**
 * En segundo plano Compose no redibuja, y la pantalla anterior conservaría en memoria lo descifrado hasta que
 * el usuario volviera. Tras un bloqueo se le deja hacerlo un momento: así descarta esa pantalla, sea cual sea.
 */
private suspend fun ComponentActivity.redrawInBackground() {
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return // ya redibuja, o lo hará onStop
    val content = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
    val recomposer = content?.findViewTreeCompositionContext() as? Recomposer ?: return
    recomposer.resumeCompositionFrameClock()
    delay(REDRAW_MS)
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
    recomposer.pauseCompositionFrameClock()
    if (!content.isLaidOut) return // nunca llegó a dibujarse
    // Hasta que se dibuja otra vez, Compose conserva lo último dibujado. No se muestra en ningún sitio.
    RenderNode("locked").run {
        content.draw(beginRecording(content.width, content.height))
        endRecording()
        discardDisplayList()
    }
}

/**
 * Reacciona a cualquier invalidación (segundo plano, pantalla apagada, timer, cambio de host) en
 * los tres niveles, también con la app en segundo plano, cuando Compose no se redibuja.
 */
@Composable
fun OnSessionInvalidated(action: (LockReason) -> Unit) {
    val sessionVault = LocalContext.current.sessionComponents.sessionVault
    val currentAction by rememberUpdatedState(action)
    LaunchedEffect(sessionVault) { sessionVault.invalidations.collect { currentAction(it) } }
}
