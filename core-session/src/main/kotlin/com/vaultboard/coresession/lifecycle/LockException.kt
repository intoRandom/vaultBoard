// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/LockException.kt

package com.vaultboard.coresession.lifecycle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coresession.vault.LockTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Límite de la biometría: no es configurable. */
private const val BIOMETRICS_MS = 60_000L

/** Dibuja el aviso de biometría y, si se usa la contraseña del teléfono, su campo de texto. */
private const val SYSTEM_UI = "com.android.systemui"

/** Motivos con los que Android avisa de que se salió con Inicio o Recientes (botones o gestos). */
private val LEAVE_REASONS = setOf("homekey", "recentapps", "fs_gesture")

/** Excepción vigente y su límite. Lógica pura, separada de Android para poder probarla. */
internal class LockExceptionState(private val now: () -> Long) {

    /** Identifica una sola salida: un resultado solo vale con el suyo y a tiempo. */
    class Ticket(val reason: LockException.Reason, val endsAt: Long, val allowedPackage: String?)

    private val _current = MutableStateFlow<Ticket?>(null)
    val current: StateFlow<Ticket?> = _current

    val isActive: Boolean
        get() = current.value.let { it != null && now() < it.endsAt }
    val isExpired: Boolean
        get() = current.value != null && !isActive

    fun begin(reason: LockException.Reason, durationMs: Long, allowedPackage: String?): Ticket =
        Ticket(reason, now() + durationMs, allowedPackage).also { _current.value = it }

    fun accepts(ticket: Ticket): Boolean = isActive && current.value === ticket

    fun end() {
        _current.value = null
    }
}

/**
 * ÚNICA forma de que una pantalla protegida no se bloquee al salir (definitions.md §5.8). No añadir otra:
 * `internal` impide usarla fuera de este módulo y ArchitectureTest comprueba quién la usa dentro.
 *
 * Termina con el resultado ([finish]) o se retira ([revoke]) y bloquea: al vencer su tiempo, con Inicio o
 * Recientes, y al escribir en otra app. Cualquier invalidación de la sesión, como apagar la pantalla,
 * también la termina. Mientras dura, su límite sustituye al de inactividad. Usar solo en el hilo principal.
 */
internal object LockException {

    enum class Reason {
        /** Elegir un archivo o una imagen ([com.vaultboard.coresession.files.PickFileButton]). */
        PICKER,
        /** Aviso de huella o PIN del teléfono. */
        BIOMETRICS
    }

    private val state = LockExceptionState { SystemClock.elapsedRealtime() }
    private val scope = MainScope()
    private var limit: Job? = null
    /** Deshace lo que [begin] cambió fuera de aquí. */
    private var release: () -> Unit = {}

    private val _revocations = MutableSharedFlow<LockReason>(extraBufferCapacity = 1)
    /** Se retiró sin resultado: las pantallas cierran el selector y se bloquean. */
    val revocations: SharedFlow<LockReason> = _revocations

    val current: StateFlow<LockExceptionState.Ticket?> = state.current
    val isActive: Boolean
        get() = state.isActive

    /** [allowedPackage]: app en la que se puede escribir mientras tanto. */
    fun begin(context: Context, reason: Reason, allowedPackage: String = SYSTEM_UI): LockExceptionState.Ticket {
        end()
        val appContext = context.applicationContext
        val session = appContext.sessionComponents
        val durationMs = when (reason) {
            Reason.PICKER -> session.lockTimes.valueOf(LockTime.PICKER)
            Reason.BIOMETRICS -> BIOMETRICS_MS
        }
        val leaveReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getStringExtra("reason") in LEAVE_REASONS) revoke()
            }
        }
        // Exportado: en algunos teléfonos lo envía el launcher. Falsificarlo solo consigue bloquear.
        @Suppress("DEPRECATION")
        ContextCompat.registerReceiver(
            appContext, leaveReceiver, IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), ContextCompat.RECEIVER_EXPORTED
        )
        session.sessionGuard.pause()
        release = {
            appContext.unregisterReceiver(leaveReceiver)
            session.sessionGuard.resume()
        }
        val ticket = state.begin(reason, durationMs, allowedPackage)
        limit = scope.launch {
            delay(durationMs)
            expire()
        }
        return ticket
    }

    /** Llegó el resultado de [ticket]. false: se bloqueó antes, y el resultado se descarta. */
    fun finish(ticket: LockExceptionState.Ticket): Boolean {
        val accepted = state.accepts(ticket)
        if (state.current.value === ticket) end()
        return accepted
    }

    /** Retira la excepción y bloquea. */
    fun revoke(reason: LockReason = LockReason.LEFT_APP) {
        if (state.current.value == null) return
        end()
        _revocations.tryEmit(reason)
    }

    /** Con el proceso suspendido, el límite pudo vencer sin ejecutarse. */
    fun revokeIfExpired() {
        if (state.isExpired) expire()
    }

    private fun expire() = revoke(
        if (state.current.value?.reason == Reason.PICKER) LockReason.PICKER_TIMEOUT else LockReason.BIOMETRICS_TIMEOUT
    )

    /** Termina sin bloquear: ya se volvió, o ya está bloqueado. */
    fun end() {
        limit?.cancel()
        limit = null
        state.end()
        release()
        release = {}
    }
}
