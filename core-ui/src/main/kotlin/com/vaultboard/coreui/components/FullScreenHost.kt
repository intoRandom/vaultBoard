// core-ui/src/main/kotlin/com/vaultboard/coreui/components/FullScreenHost.kt

package com.vaultboard.coreui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics

@Stable
private class FullScreenLayer {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
}

private val LocalFullScreenLayer = staticCompositionLocalOf<FullScreenLayer> { error("Falta FullScreenHost") }

/**
 * Permite que [content] muestre algo con [FullScreen] por encima de los menús. No es un diálogo a
 * propósito: sería otra ventana, sin las protecciones de la pantalla (definitions.md §5.8).
 */
@Composable
fun FullScreenHost(content: @Composable () -> Unit) {
    val layer = remember { FullScreenLayer() }
    Box(Modifier.fillMaxSize()) {
        // Lo que queda tapado tampoco debe leerlo el lector de pantalla.
        Box(if (layer.content == null) Modifier else Modifier.clearAndSetSemantics {}) {
            CompositionLocalProvider(LocalFullScreenLayer provides layer, content = content)
        }
        layer.content?.let { shown ->
            Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { shown() } }
        }
    }
}

/** Muestra [content] a pantalla completa mientras esté en la composición. Atrás llama a [onClose]. */
@Composable
fun FullScreen(onClose: () -> Unit, content: @Composable () -> Unit) {
    val layer = LocalFullScreenLayer.current
    val currentContent by rememberUpdatedState(content)
    val currentOnClose by rememberUpdatedState(onClose)
    DisposableEffect(layer) {
        layer.content = {
            BackHandler { currentOnClose() }
            currentContent()
        }
        onDispose { layer.content = null }
    }
}
