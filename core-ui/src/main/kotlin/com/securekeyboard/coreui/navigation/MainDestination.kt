// core-ui/src/main/kotlin/com/securekeyboard/coreui/navigation/MainDestination.kt

package com.securekeyboard.coreui.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Conector de pantallas de primer nivel de la Main App. Cada feature expone su destino y la app
 * arma la lista; agregar una sección nueva (p. ej. vault) no requiere tocar este módulo ni las
 * demás features.
 */
class MainDestination(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val content: @Composable () -> Unit
)

@Composable
fun BottomNavBar(
    destinations: List<MainDestination>,
    selectedId: String,
    onSelected: (String) -> Unit
) {
    NavigationBar {
        destinations.forEach { destination ->
            NavigationBarItem(
                selected = destination.id == selectedId,
                onClick = { onSelected(destination.id) },
                icon = { Icon(destination.icon, contentDescription = destination.label) },
                label = { Text(destination.label) }
            )
        }
    }
}
