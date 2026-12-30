// core-session/src/main/kotlin/com/vaultboard/coresession/lifecycle/SecureActivity.kt

package com.vaultboard.coresession.lifecycle

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.vaultboard.coresession.vault.LockReason

/** Outside the range used by ActivityResultRegistry (from 65536). */
private const val PICKER_REQUEST = 1

/**
 * Mandatory base for every screen with sensitive data (definitions.md §5.8, checked by
 * ArchitectureTest): applies the protections and joins locking and closing the picker in a single action.
 */
abstract class SecureActivity : ComponentActivity() {

    private var onPicked: ((Uri?) -> Unit)? = null

    /** Forgets or invalidates what was being shown. */
    protected abstract fun onLock(reason: LockReason)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installSecureScreen(closePicker = ::closePicker, onLock = ::onLock)
    }

    /**
     * For PickFileButton only. It does not use rememberLauncherForActivityResult because that does not give
     * the code needed to close that window later.
     */
    @Suppress("DEPRECATION")
    internal fun openPicker(intent: Intent, onResult: (Uri?) -> Unit) {
        startActivityForResult(intent, PICKER_REQUEST)
        onPicked = onResult
    }

    private fun closePicker() {
        onPicked = null
        finishActivity(PICKER_REQUEST) // also in the background; does nothing if it is not open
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
