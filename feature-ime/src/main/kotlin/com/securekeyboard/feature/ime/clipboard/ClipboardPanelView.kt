// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/clipboard/ClipboardPanelView.kt

package com.securekeyboard.feature.ime.clipboard

import com.securekeyboard.feature.ime.keyboard.KeyboardInputConnection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape as ShapeRC
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Occupies the same space the letter/symbol grid normally uses (doc: "se debe mostrar ... abajo de
 * TopActionRow", "no debe modificar las dimensiones del layout original"). Current value is read
 * live from the system clipboard by the caller; history entries come from ClipboardHistory. Tap =
 * paste + close.
 */
@Composable
fun ClipboardPanelView(
        currentValue: String?,
        historyEntries: List<String>,
        connection: KeyboardInputConnection,
        onEntrySelected: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            if (currentValue != null) {
                item {
                    ClipboardEntryRow(currentValue) {
                        connection.commitText(currentValue)
                        onEntrySelected()
                    }
                }
                item { HorizontalDivider() }
            }

            items(historyEntries) { entry ->
                ClipboardEntryRow(entry) {
                    connection.commitText(entry)
                    onEntrySelected()
                }
            }
        }
    }
}

@Composable
private fun ClipboardEntryRow(value: String, onClick: () -> Unit) {
    Surface(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            shape = ShapeRC(6.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            onClick = onClick
    ) {
        Text(
                text = value,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(12.dp)
        )
    }
}
