// core-session/src/main/kotlin/com/vaultboard/coresession/keyboard/KeyboardGate.kt

package com.vaultboard.coresession.keyboard

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton

/**
 * Shows [content] only if vaultBoard is the selected keyboard; otherwise, the guide to enable it.
 * This way no third-party keyboard receives a passphrase or a message, from the very first time: it wraps
 * the whole Main App (it is the first step of the wizard) and the crypto panel.
 *
 * When the keyboard is changed with the app open, [content] leaves the composition and its fields are lost.
 */
@Composable
fun KeyboardGate(content: @Composable () -> Unit) {
    val status = rememberKeyboardStatus()
    if (status == KeyboardStatus.ACTIVE) {
        content()
        return
    }

    val context = LocalContext.current
    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
    val enabled = status != KeyboardStatus.DISABLED
    Box(modifier = Modifier.safeDrawingPadding()) {
        MenuScreen(
            title = stringResource(R.string.keyboard_gate_title),
            description = stringResource(R.string.keyboard_gate_description),
            blocks = listOf(
                {
                    Text(
                        stringResource(
                            if (enabled) R.string.keyboard_gate_enable_done else R.string.keyboard_gate_enable
                        )
                    )
                },
                {
                    val label = stringResource(R.string.keyboard_gate_enable_action)
                    if (enabled) SecondaryButton(label, onClick = openSettings)
                    else PrimaryButton(label, onClick = openSettings)
                },
                {
                    if (enabled) {
                        Text(stringResource(R.string.keyboard_gate_select))
                        PrimaryButton(stringResource(R.string.keyboard_gate_select_action), onClick = {
                            context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
                        })
                    }
                }
            )
        )
    }
}
