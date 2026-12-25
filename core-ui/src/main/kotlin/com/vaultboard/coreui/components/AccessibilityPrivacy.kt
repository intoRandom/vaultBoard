// core-ui/src/main/kotlin/com/vaultboard/coreui/components/AccessibilityPrivacy.kt

package com.vaultboard.coreui.components

import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Android 14+: oculta esta vista y sus hijas a los servicios de accesibilidad que no se declaran
 * como herramienta de ayuda. En versiones anteriores no es posible; el IDS avisa de ellos.
 */
fun View.restrictToAccessibilityTools(restrict: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    setAccessibilityDataSensitive(
        if (restrict) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_AUTO
    )
}

/** Dentro de un menú: se dibuja en su propia ventana, que no hereda la restricción de la pantalla. */
@Composable
internal fun RestrictPopupToAccessibilityTools() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.rootView.restrictToAccessibilityTools(true)
        onDispose { }
    }
}
