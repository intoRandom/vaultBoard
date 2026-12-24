// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureActivity.kt

package com.vaultboard.coresession.lifecycle

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.vaultboard.coresession.vault.LockReason

/** Fuera del rango que usa ActivityResultRegistry (desde 65536). */
private const val PICKER_REQUEST = 1

/**
 * Base obligatoria de toda pantalla con datos sensibles (definitions.md §5.8, comprobado por
 * ArchitectureTest): aplica las protecciones y une en una sola acción bloquear y cerrar el selector.
 */
abstract class SecureActivity : ComponentActivity() {

    private var onPicked: ((Uri?) -> Unit)? = null

    /** Olvida o invalida lo que se estaba mostrando. */
    protected abstract fun onLock(reason: LockReason)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installSecureScreen(closePicker = ::closePicker, onLock = ::onLock)
    }

    /**
     * Solo para PickFileButton. No usa rememberLauncherForActivityResult porque no da el código que hace
     * falta para cerrar después esa ventana.
     */
    @Suppress("DEPRECATION")
    internal fun openPicker(intent: Intent, onResult: (Uri?) -> Unit) {
        startActivityForResult(intent, PICKER_REQUEST)
        onPicked = onResult
    }

    private fun closePicker() {
        onPicked = null
        finishActivity(PICKER_REQUEST) // también en segundo plano; no hace nada si no está abierto
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != PICKER_REQUEST) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val deliver = onPicked
        onPicked = null
        deliver?.invoke(data?.data?.takeIf { resultCode == RESULT_OK })
    }
}
