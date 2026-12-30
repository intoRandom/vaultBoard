// core-ui/src/main/kotlin/com/vaultboard/coreui/components/AccessibilityPrivacy.kt

package com.vaultboard.coreui.components

import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Android 14+: hides this view and its children from accessibility services that don't declare
 * themselves as an accessibility tool. Not possible on earlier versions; the IDS reports them.
 */
fun View.restrictToAccessibilityTools(restrict: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    setAccessibilityDataSensitive(
        if (restrict) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_AUTO
    )
}

/** Inside a menu: it is drawn in its own window, which does not inherit the screen's restriction. */
@Composable
internal fun RestrictPopupToAccessibilityTools() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.rootView.restrictToAccessibilityTools(true)
        onDispose { }
    }
}
