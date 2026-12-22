// core-ui/src/main/kotlin/com/vaultboard/coreui/components/Lists.kt

package com.vaultboard.coreui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Fila de lista con borde: título, descripción opcional y acción al final. */
@Composable
fun ItemCard(title: String, description: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title)
                if (description != null) DescriptionText(description)
            }
            trailing?.invoke()
        }
    }
}

class SelectorOption<T>(val value: T, val title: String, val description: String)

/** Selección única entre pocas opciones, cada una con su explicación. */
@Composable
fun <T> OptionSelector(
    options: List<SelectorOption<T>>,
    selected: T?,
    onSelected: (T) -> Unit,
    error: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(modifier = Modifier.selectableGroup()) {
            options.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected == option.value,
                            role = Role.RadioButton,
                            onClick = { onSelected(option.value) }
                        )
                        .padding(vertical = 12.dp)
                ) {
                    RadioButton(selected = selected == option.value, onClick = null)
                    Column {
                        Text(option.title)
                        DescriptionText(option.description)
                    }
                }
            }
        }
        if (error != null) ErrorText(error)
    }
}
