// core-session/src/main/kotlin/com/vaultboard/coresession/vault/HighKey.kt

package com.vaultboard.coresession.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated

/**
 * DB_KEY de High mientras dura una pantalla (definitions.md §5.4). En Low y Medium queda vacía: la
 * key la tiene [SessionVault]. Único sitio donde una pantalla puede conservarla.
 */
class HighKey {

    var value: ByteArray? = null
        private set

    /** Pasa a ser dueño de [key] y borra la anterior. */
    fun replace(key: ByteArray?) {
        if (key === value) return
        value?.fill(0)
        value = key
    }

    fun clear() = replace(null)
}

/**
 * [HighKey] que se borra sola al salir de la pantalla y al invalidarse la sesión, también en segundo
 * plano. [onClear] borra a la vez los demás datos sensibles de la pantalla.
 */
@Composable
fun rememberHighKey(onClear: () -> Unit = {}): HighKey {
    val key = remember { HighKey() }
    val currentOnClear by rememberUpdatedState(onClear)
    fun clearAll() {
        key.clear()
        currentOnClear()
    }
    // En segundo plano Compose no se redibuja: no basta con onDispose.
    OnSessionInvalidated { clearAll() }
    DisposableEffect(key) { onDispose { clearAll() } }
    return key
}
