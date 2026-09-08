// app/src/main/kotlin/com/securekeyboard/app/ui/theme/SecureKeyboardTheme.kt

package com.securekeyboard.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * System color only — no custom theming/personalization (doc: "solo quisiera que el teclado tuviera
 * el color de system, nada de temas"). Dynamic color on API 31+, static light/dark fallback below
 * that (min SDK 26).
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

    MaterialTheme(colorScheme = colorScheme, content = content)
}
