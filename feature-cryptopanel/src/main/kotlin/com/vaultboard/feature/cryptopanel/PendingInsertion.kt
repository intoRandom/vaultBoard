// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/PendingInsertion.kt

package com.vaultboard.feature.cryptopanel

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Texto ya cifrado que espera volver a la app de origen. Vive solo en memoria y no pasa por el
 * clipboard del sistema.
 *
 * El teclado intenta insertarlo solo durante [AUTO_WINDOW_MS] tras cerrarse el panel; pasado ese
 * plazo únicamente se inserta si el usuario lo pide. Se conserva hasta insertarse o hasta cifrar
 * otro mensaje.
 */
class PendingInsertion(private val now: () -> Long = SystemClock::elapsedRealtime) {

    data class Pending(val text: String, val hostPackage: String, val readyAt: Long)

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending

    fun put(text: String, hostPackage: String) {
        _pending.value = Pending(text, hostPackage, now())
    }

    /** Solo la app de origen puede recibirlo. */
    fun forHost(packageName: String?): Pending? = _pending.value?.takeIf { it.hostPackage == packageName }

    fun forAutoInsertion(packageName: String?): Pending? =
        forHost(packageName)?.takeIf { now() - it.readyAt <= AUTO_WINDOW_MS }

    /** Descarta [inserted]; no toca un mensaje más nuevo que haya llegado mientras tanto. */
    fun clear(inserted: Pending) {
        _pending.compareAndSet(inserted, null)
    }

    companion object {
        const val AUTO_WINDOW_MS = 2_000L
    }
}
