// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/PendingInsertion.kt

package com.vaultboard.feature.cryptopanel

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Already encrypted text waiting to return to the source app. It lives only in memory and does not go
 * through the system clipboard.
 *
 * The keyboard tries to insert it on its own during [AUTO_WINDOW_MS] after the panel closes; past that
 * period it is only inserted if the user asks. It is kept until inserted or until another message is
 * encrypted.
 */
class PendingInsertion(private val now: () -> Long = SystemClock::elapsedRealtime) {

    data class Pending(val text: String, val hostPackage: String, val readyAt: Long)

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending

    fun put(text: String, hostPackage: String) {
        _pending.value = Pending(text, hostPackage, now())
    }

    /** Only the source app can receive it. */
    fun forHost(packageName: String?): Pending? = _pending.value?.takeIf { it.hostPackage == packageName }

    fun forAutoInsertion(packageName: String?): Pending? =
        forHost(packageName)?.takeIf { now() - it.readyAt <= AUTO_WINDOW_MS }

    /** Discards [inserted]; does not touch a newer message that arrived in the meantime. */
    fun clear(inserted: Pending) {
        _pending.compareAndSet(inserted, null)
    }

    companion object {
        const val AUTO_WINDOW_MS = 2_000L
    }
}
