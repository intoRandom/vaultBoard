// core-session/src/main/kotlin/com/vaultboard/coresession/ui/RiskGate.kt

package com.vaultboard.coresession.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.vaultboard.corei18n.R
import com.vaultboard.coreids.Alert
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation

/**
 * Escanea antes de mostrar [content] (definitions.md §11). Al desbloquear o configurar, las alertas
 * se confirman escribiendo una palabra. Con la sesión ya abierta, una alerta que el usuario no ha
 * visto la cierra: el siguiente desbloqueo la mostrará.
 */
@Composable
internal fun RiskGate(mode: AuthBlockMode, content: @Composable () -> Unit) {
    val session = LocalContext.current.sessionComponents
    val entering = mode == AuthBlockMode.LOGIN || mode == AuthBlockMode.SETUP_NEW
    var allowed by remember { mutableStateOf(false) }
    var alerts by remember { mutableStateOf(emptyList<Alert>()) }

    LaunchedEffect(Unit) {
        when {
            entering -> {
                alerts = session.riskMonitor.scanForUnlock()
                allowed = alerts.isEmpty()
            }
            session.riskMonitor.hasUnseenAlerts() -> session.sessionVault.invalidate(LockReason.NEW_ALERT)
            else -> allowed = true
        }
    }

    when {
        allowed -> content()
        alerts.isEmpty() -> LoadingBlock(stringResource(R.string.alerts_checking))
        else -> RiskWarning(alerts, onConfirmed = {
            session.riskMonitor.accept(alerts)
            allowed = true
        })
    }
}

@Composable
private fun RiskWarning(alerts: List<Alert>, onConfirmed: () -> Unit) {
    val resources = LocalResources.current
    val challenge = remember { RiskChallenge(resources.getStringArray(R.array.alert_words).toList()) }
    var word by remember { mutableStateOf(challenge.word) }
    var answer by remember { mutableStateOf("") }
    val validation = rememberFieldValidation(answer) {
        if (it.isBlank()) resources.getString(R.string.alerts_word_required) else null
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.alerts_found), style = MaterialTheme.typography.titleMedium)
        alerts.forEach { ItemCard(title = it.risk.title(), description = it.risk.description()) }
        Text(
            highlightWord(stringResource(R.string.alerts_word_instructions, word), word),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        VaultTextField(
            value = answer,
            onValueChange = { answer = it },
            label = stringResource(R.string.alerts_word),
            error = validation.error,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
        )
        PrimaryButton(stringResource(R.string.action_continue), onClick = {
            if (validation.validate()) {
                if (challenge.matches(answer)) {
                    onConfirmed()
                } else {
                    challenge.renew()
                    word = challenge.word
                    validation.reject(resources.getString(R.string.alerts_word_incorrect))
                }
            }
        })
    }
}

/** La palabra, como un recuadro de código dentro de la frase: se distingue sin sacarla del texto. */
@Composable
private fun highlightWord(text: String, word: String): AnnotatedString {
    val style = SpanStyle(
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        background = MaterialTheme.colorScheme.primaryContainer,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold
    )
    return buildAnnotatedString {
        append(text.substringBefore(word))
        // Espacios que no se separan de la palabra: dan margen al recuadro.
        withStyle(style) { append("\u00A0$word\u00A0") }
        append(text.substringAfter(word))
    }
}
