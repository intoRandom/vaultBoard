// core-ui/src/main/kotlin/com/vaultboard/coreui/theme/VaultBoardTheme.kt

package com.vaultboard.coreui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * System color only — no custom theming/personalization (dynamic color, min SDK 31).
 *
 * Wraps content in a Surface so LocalContentColor resolves against colorScheme.background (Text
 * without an explicit color otherwise defaults to black regardless of theme, since nothing derives
 * a content color without a Surface/Scaffold in the tree).
 */
@Composable
fun VaultBoardTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()

    val colorScheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialTheme(colorScheme = colorScheme) {
        Surface(color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
