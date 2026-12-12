// core-ui/src/main/kotlin/com/securekeyboard/coreui/theme/SecureKeyboardTheme.kt

package com.securekeyboard.coreui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * System color only — no custom theming/personalization. Dynamic color on API 31+, static
 * light/dark fallback below that (min SDK 26).
 *
 * Wraps content in a Surface so LocalContentColor resolves against colorScheme.background (Text
 * without an explicit color otherwise defaults to black regardless of theme, since nothing derives
 * a content color without a Surface/Scaffold in the tree).
 */
@Composable
fun SecureKeyboardTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()

    val colorScheme =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (isDark) darkColorScheme() else lightColorScheme()
            }

            MaterialTheme(colorScheme = colorScheme) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
}