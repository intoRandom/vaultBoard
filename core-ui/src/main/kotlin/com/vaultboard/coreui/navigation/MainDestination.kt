// core-ui/src/main/kotlin/com/vaultboard/coreui/navigation/MainDestination.kt

package com.vaultboard.coreui.navigation

import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource

/**
 * Connector for the Main App's top-level screens. Each feature exposes its destination and the app
 * builds the list; adding a new section (e.g. vault) does not require touching this module or the
 * other features.
 */
class MainDestination(
    val id: String,
    @param:StringRes val label: Int,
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
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(stringResource(destination.label)) }
            )
        }
    }
}
