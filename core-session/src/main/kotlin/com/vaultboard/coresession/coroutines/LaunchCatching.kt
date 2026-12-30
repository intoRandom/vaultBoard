// core-session/src/main/kotlin/com/vaultboard/coresession/coroutines/LaunchCatching.kt

package com.vaultboard.coresession.coroutines

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A launch that never lets an exception escape (uncaught, it closes the app). Cancellation is not
 * an error and is propagated. Use it for every coroutine launched from the UI or the Service.
 */
fun CoroutineScope.launchCatching(onError: (Exception) -> Unit, block: suspend CoroutineScope.() -> Unit): Job =
    launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the type: the message could contain user data.
            Log.w("vaultBoard", "Error: ${e.javaClass.name}")
            onError(e)
        }
    }
