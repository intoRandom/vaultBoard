// core-session/src/main/kotlin/com/vaultboard/coresession/vault/HighKey.kt

package com.vaultboard.coresession.vault

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated

/**
 * High's DB_KEY for as long as a screen lasts (docs/design.md §5.4). In Low and Medium it stays empty: the
 * key is held by [SessionVault]. The only place where a screen may keep it.
 */
class HighKey {

    var value: ByteArray? = null
        private set

    /** Takes ownership of [key] and erases the previous one. */
    fun replace(key: ByteArray?) {
        if (key === value) return
        value?.fill(0)
        value = key
    }

    fun clear() = replace(null)
}

/**
 * [HighKey] that erases itself when leaving the screen and when the session is invalidated, also in the
 * background. [onClear] erases the screen's other sensitive data at the same time.
 */
@Composable
fun rememberHighKey(onClear: () -> Unit = {}): HighKey {
    val key = remember { HighKey() }
    val currentOnClear by rememberUpdatedState(onClear)
    fun clearAll() {
        key.clear()
        currentOnClear()
    }
    // In the background Compose does not redraw: onDispose is not enough.
    OnSessionInvalidated { clearAll() }
    DisposableEffect(key) { onDispose { clearAll() } }
    return key
}
