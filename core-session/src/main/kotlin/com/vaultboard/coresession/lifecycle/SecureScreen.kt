// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureScreen.kt

package com.vaultboard.coresession.lifecycle

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coresession.auth.BiometricGateChannel
import com.vaultboard.coresession.sessionComponents
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Margen para volver a primer plano tras cerrarse el prompt biométrico. */
private const val RETURN_FROM_BIOMETRICS_MS = 1_000L

/** Qué hacer cuando una pantalla protegida deja de verse. */
internal enum class LeaveAction {
    KEEP, WAIT_FOR_BIOMETRICS, LOCK;

    companion object {
        fun resolve(changingConfiguration: Boolean, externalFlow: Boolean, biometrics: Boolean): LeaveAction = when {
            changingConfiguration || externalFlow -> KEEP
            biometrics -> WAIT_FOR_BIOMETRICS
            else -> LOCK
        }
    }
}

/**
 * Salida a otra app que debe volver aquí con un resultado (elegir una imagen o un archivo): no bloquea al salir,
 * pero solo durante [MAX_MS] desde que empieza, se muestre encima de la app o a pantalla completa.
 * El timer, el apagado de pantalla y el cambio de host siguen aplicando mientras tanto.
 *
 * No usar para salidas sin retorno, como Compartir: esas deben bloquear.
 */
object ExternalFlow {

    internal const val MAX_MS = 60_000L

    private var startedAt: Long? = null

    /** Tiempo que queda (0 = vencido), o null si no hay ninguna salida en curso. */
    internal fun remainingMs(now: Long = SystemClock.elapsedRealtime()): Long? =
        startedAt?.let { (it + MAX_MS - now).coerceAtLeast(0) }

    /** Hay otra app abierta que debe devolver un resultado: es un paso de vaultBoard, no otro host. */
    val isActive: Boolean
        get() = (remainingMs() ?: 0) > 0

    fun launch(start: () -> Unit) = launch(SystemClock.elapsedRealtime(), start)

    internal fun launch(now: Long, start: () -> Unit) {
        startedAt = now
        try {
            start()
        } catch (e: Exception) {
            startedAt = null
            throw e
        }
    }

    internal fun finish() {
        startedAt = null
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
 * Android 14+: oculta esta vista y sus hijas a los servicios de accesibilidad que no se declaran
 * como herramienta de ayuda. En versiones anteriores no es posible; el IDS avisa de ellos.
 */
fun View.restrictToAccessibilityTools(restrict: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    setAccessibilityDataSensitive(
        if (restrict) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_AUTO
    )
}

/**
 * Regla única de ciclo de vida para las pantallas con datos sensibles (Main App y panel cripto,
 * definitions.md §5.8): ejecuta [onBackground] al pasar a segundo plano y bloquea capturas, ventanas
 * superpuestas y la lectura por accesibilidad.
 *
 * La rotación y demás cambios de configuración no recrean la actividad: cada una los declara en
 * `android:configChanges` y Compose se redibuja solo, sin perder formularios ni operaciones en curso.
 *
 * Con [Window.blockCaptures], Android tampoco guarda la miniatura de Recientes: la dibuja con el
 * color de fondo del tema. Ese dibujo es del sistema y no admite contenido propio (icono, blur).
 */
fun ComponentActivity.installSecureScreen(onBackground: () -> Unit) {
    window.blockCaptures(true)
    window.blockOverlays()
    window.decorView.restrictToAccessibilityTools(true)
    enableEdgeToEdge()
    // Sin recreación, los iconos de las barras no seguirían un cambio de tema claro/oscuro.
    addOnConfigurationChangedListener { enableEdgeToEdge() }

    lifecycle.addObserver(object : DefaultLifecycleObserver {
        private var externalFlowLimit: Job? = null

        // Si el proceso estuvo suspendido, el límite pudo vencer sin ejecutarse: se comprueba al volver.
        override fun onStart(owner: LifecycleOwner) {
            if (ExternalFlow.remainingMs() == 0L) onBackground()
        }

        override fun onResume(owner: LifecycleOwner) {
            externalFlowLimit?.cancel()
            ExternalFlow.finish()
        }

        override fun onPause(owner: LifecycleOwner) {
            val remaining = ExternalFlow.remainingMs() ?: return
            externalFlowLimit = lifecycleScope.launch {
                delay(remaining)
                onBackground()
            }
        }

        override fun onStop(owner: LifecycleOwner) {
            when (LeaveAction.resolve(
                changingConfiguration = isChangingConfigurations,
                externalFlow = ExternalFlow.isActive,
                biometrics = BiometricGateChannel.inFlight.value
            )) {
                LeaveAction.KEEP -> Unit
                LeaveAction.LOCK -> onBackground()
                // El PIN del sistema puede tapar la pantalla del todo: se espera a que termine y, si
                // el usuario no volvió, se bloquea igual.
                LeaveAction.WAIT_FOR_BIOMETRICS -> lifecycleScope.launch {
                    BiometricGateChannel.inFlight.first { !it }
                    delay(RETURN_FROM_BIOMETRICS_MS)
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) onBackground()
                }
            }
        }
    })
}

/**
 * Reacciona a cualquier invalidación (segundo plano, pantalla apagada, timer, cambio de host) en
 * los tres niveles, también con la app en segundo plano, cuando Compose no se redibuja.
 */
@Composable
fun OnSessionInvalidated(action: () -> Unit) {
    val sessionVault = LocalContext.current.sessionComponents.sessionVault
    val currentAction by rememberUpdatedState(action)
    LaunchedEffect(sessionVault) { sessionVault.invalidations.collect { currentAction() } }
}
