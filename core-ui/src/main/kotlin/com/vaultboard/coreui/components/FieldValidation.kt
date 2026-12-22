// core-ui/src/main/kotlin/com/vaultboard/coreui/components/FieldValidation.kt

package com.vaultboard.coreui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue

/**
 * Validación de un campo de formulario. El error no aparece mientras el usuario escribe por primera
 * vez: se muestra al intentar continuar y desde ahí se actualiza en vivo hasta corregirlo.
 *
 * Regla de uso: el botón de acción queda siempre habilitado y llama a [validateAll]; un botón
 * deshabilitado (o que no hace nada) no explica qué falta.
 */
@Stable
class FieldValidation internal constructor(private val currentRuleError: () -> String?) {

    private var attempted by mutableStateOf(false)
    private var rejection by mutableStateOf<String?>(null)

    /** Mensaje a mostrar bajo el campo, o null. */
    val error: String?
        get() = rejection ?: if (attempted) currentRuleError() else null

    fun validate(): Boolean {
        attempted = true
        rejection = null
        return currentRuleError() == null
    }

    /** Error que solo se conoce tras procesar el valor (p. ej. passphrase incorrecta). */
    fun reject(message: String) {
        rejection = message
    }

    internal fun clearRejection() {
        rejection = null
    }
}

/** [rule] devuelve el mensaje de error o null si el valor es válido. */
@Composable
fun rememberFieldValidation(value: String, rule: (String) -> String?): FieldValidation {
    val currentValue by rememberUpdatedState(value)
    val currentRule by rememberUpdatedState(rule)
    val validation = remember { FieldValidation { currentRule(currentValue) } }
    // El rechazo corresponde al valor enviado: al editarlo deja de aplicar.
    LaunchedEffect(value) { validation.clearRejection() }
    return validation
}

/** Valida todos (sin cortar en el primero) para mostrar todos los errores a la vez. */
fun validateAll(vararg fields: FieldValidation): Boolean = fields.map { it.validate() }.all { it }
