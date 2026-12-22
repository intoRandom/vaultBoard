// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureScreen.kt

package com.vaultboard.coresession.lifecycle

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
 * Salida esperada a otra app que debe volver aquí (elegir imagen, compartir): no bloquea al salir.
 * El timer, el apagado de pantalla y el cambio de host siguen aplicando mientras tanto.
 */
object ExternalFlow {

    internal var inProgress = false
        private set

    fun launch(start: () -> Unit) {
        inProgress = true
        try {
            start()
        } catch (e: Exception) {
            inProgress = false
            throw e
        }
    }

    internal fun finish() {
        inProgress = false
    }
}

/**
 * Regla única de ciclo de vida para las pantallas con datos sensibles (Main App y panel cripto,
 * definitions.md §5.8): ejecuta [onBackground] al pasar a segundo plano.
 *
 * La rotación y demás cambios de configuración no recrean la actividad: cada una los declara en
 * `android:configChanges` y Compose se redibuja solo, sin perder formularios ni operaciones en curso.
 */
fun ComponentActivity.installSecureScreen(onBackground: () -> Unit) {
    enableEdgeToEdge()
    // Sin recreación, los iconos de las barras no seguirían un cambio de tema claro/oscuro.
    addOnConfigurationChangedListener { enableEdgeToEdge() }

    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onResume(owner: LifecycleOwner) = ExternalFlow.finish()

        override fun onStop(owner: LifecycleOwner) {
            when (LeaveAction.resolve(
                changingConfiguration = isChangingConfigurations,
                externalFlow = ExternalFlow.inProgress,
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
