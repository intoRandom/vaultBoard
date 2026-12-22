// core-session/src/main/kotlin/com/vaultboard/coresession/coroutines/LaunchCatching.kt

package com.vaultboard.coresession.coroutines

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * launch que nunca deja escapar una excepción (sin captura, cierra la app). La cancelación no es
 * un error y se propaga. Usar en toda corrutina lanzada desde UI o el Service.
 */
fun CoroutineScope.launchCatching(onError: (Exception) -> Unit, block: suspend CoroutineScope.() -> Unit): Job =
    launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Solo el tipo: el mensaje podría contener datos del usuario.
            Log.w("vaultBoard", "Error: ${e.javaClass.name}")
            onError(e)
        }
    }
