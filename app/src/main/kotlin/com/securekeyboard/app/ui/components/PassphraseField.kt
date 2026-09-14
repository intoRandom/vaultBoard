// app/src/main/kotlin/com/securekeyboard/app/ui/components/PassphraseField.kt

package com.securekeyboard.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation

/**
 * Reusable masked passphrase input with a show/hide toggle. Used anywhere a passphrase is entered
 * (login, wizard, future change-passphrase screen) — one implementation, no duplicated masking
 * logic.
 */
@Composable
fun PassphraseField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String = "Passphrase",
        modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    TextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            visualTransformation =
                    if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                            imageVector =
                                    if (visible) Icons.Filled.VisibilityOff
                                    else Icons.Filled.Visibility,
                            contentDescription =
                                    if (visible) "Hide passphrase" else "Show passphrase"
                    )
                }
            },
            modifier = modifier
    )
}
