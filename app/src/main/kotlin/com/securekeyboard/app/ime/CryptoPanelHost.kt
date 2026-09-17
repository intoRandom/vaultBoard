// app/src/main/kotlin/com/securekeyboard/app/ime/CryptoPanelHost.kt

package com.securekeyboard.app.ime

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.securekeyboard.app.ui.components.MenuScreen
import com.securekeyboard.app.session.SecurityLevel

/**
 * Purely presentational — all login orchestration lives in SecureInputMethodService, which survives
 * the ComposeView being torn down while BiometricGateActivity is on top (the Composable itself does
 * not). This host only reflects whatever state the Service hands it.
 */
@Composable
fun CryptoPanelHost(
        level: SecurityLevel?,
        uiState: CryptoPanelUiState,
		passphrase: String,
        onPassphraseSubmit: (String) -> Unit,
        onRetry: () -> Unit,
		onClose: () -> Unit
) {
    val currentLevel = level ?: return

    MenuScreen(
        title = "Secure Keyboard",
        onBack = onClose,
        blocks = listOf(
            {
                when (uiState) {
                    is CryptoPanelUiState.EnterPassphrase -> {
                        Column {
                            if (currentLevel != SecurityLevel.LOW) {
                                TextField(
                                    value = passphrase,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Passphrase") }
                                )
                            }
                            Button(onClick = { onPassphraseSubmit(passphrase) }) { Text("Unlock") }
                        }
                    }
                    is CryptoPanelUiState.Authenticating -> {
                        Text("Verifying...")
                    }
                    is CryptoPanelUiState.Unlocked -> {
                        CryptoPanelPlaceholder()
                    }
                    is CryptoPanelUiState.Error -> {
                        Column {
                            Text(uiState.message)
                            Button(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
            }
		)
    )
}

@Composable
private fun CryptoPanelPlaceholder() {
    Text("Crypto panel — unlocked")
}
