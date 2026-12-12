// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/keyboard/KeyboardView.kt

package com.securekeyboard.feature.ime.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securekeyboard.feature.ime.clipboard.ClipboardPanelView
import com.securekeyboard.feature.ime.keyboard.keys.KeyboardLayoutRenderer
import com.securekeyboard.feature.ime.keyboard.keys.TopActionRow
import com.securekeyboard.feature.ime.keyboard.layout.LayoutDefinitions
import com.securekeyboard.feature.ime.keyboard.layout.ShiftState

private const val PANEL_HEIGHT_PERCENT_OF_SCREEN = 0.33f
private val PANEL_HEIGHT_MIN = 220.dp
private val PANEL_HEIGHT_MAX = 320.dp
private val MIN_KEY_FONT_SIZE = 14.sp
private val MAX_KEY_FONT_SIZE = 20.sp
private const val DOUBLE_TAP_WINDOW_MS = 300L
private const val OVERLAY_HEIGHT_PERCENT_OF_SCREEN = 0.85f

/** Acciones que el teclado dispara hacia el Service. */
class KeyboardActions(
    val onOpenCryptoPanel: () -> Unit,
    val onOpenClipboard: () -> Unit,
    val onOpenMainApp: () -> Unit,
    val onMoveCursor: (deltaChars: Int) -> Unit
)

/** Lo que muestra el panel del clipboard propio. */
class ClipboardPanelData(
    val currentValue: String?,
    val historyEntries: List<String>,
    val onEntrySelected: () -> Unit
)

/**
 * Panel que se superpone sobre las teclas (hoy el panel cripto; mañana cualquier otro, p. ej. el
 * vault). Mientras está presente, toda pulsación y pegado del clipboard propio va a [inputTarget],
 * nunca al input del host.
 */
class KeyboardOverlay(
    val inputTarget: KeyboardInputConnection,
    val content: @Composable () -> Unit
)

@Composable
fun KeyboardView(
    connection: KeyboardInputConnection,
    mode: KeyboardMode,
    resetSignal: Int,
    panelDisplay: PanelDisplay,
    actions: KeyboardActions,
    clipboard: ClipboardPanelData,
    overlay: KeyboardOverlay?
) {
    var currentMode by remember { mutableStateOf(mode) }
    var shiftState by remember { mutableStateOf(ShiftState.OFF) }

    LaunchedEffect(resetSignal) {
        currentMode = mode
        shiftState = ShiftState.OFF
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val panelHeight = (screenHeightDp * PANEL_HEIGHT_PERCENT_OF_SCREEN).dp
        .coerceIn(PANEL_HEIGHT_MIN, PANEL_HEIGHT_MAX)

    val effectiveConnection = overlay?.inputTarget ?: connection

    val density = LocalDensity.current
    val keyFontSizeSp = remember(panelHeight, density) {
        with(density) {
            (panelHeight / 8)
                .coerceIn(MIN_KEY_FONT_SIZE.toDp(), MAX_KEY_FONT_SIZE.toDp())
                .toSp()
        }
    }
    val keyIconSize = remember(panelHeight) { panelHeight / 10 }

    val totalHeight =
        if (overlay != null) (screenHeightDp * OVERLAY_HEIGHT_PERCENT_OF_SCREEN).dp else panelHeight

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (overlay != null) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                overlay.content()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(panelHeight)
                .padding(4.dp)
        ) {
            TopActionRow(
                onOpenCryptoPanel = actions.onOpenCryptoPanel,
                onOpenClipboard = actions.onOpenClipboard,
                onOpenMainApp = actions.onOpenMainApp
            )

            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (panelDisplay) {
                    PanelDisplay.CLIPBOARD -> ClipboardPanelView(
                        currentValue = clipboard.currentValue,
                        historyEntries = clipboard.historyEntries,
                        connection = effectiveConnection,
                        onEntrySelected = clipboard.onEntrySelected
                    )
                    PanelDisplay.KEYBOARD -> {
                        val layoutSpec = remember(currentMode) {
                            when (currentMode) {
                                KeyboardMode.LETTERS -> LayoutDefinitions.getLettersLayout(
                                    getShiftState = { shiftState },
                                    onKeyPressed = {
                                        if (shiftState == ShiftState.ONCE) shiftState = ShiftState.OFF
                                    },
                                    onModeChange = { currentMode = it }
                                )
                                KeyboardMode.SYMBOLS_1 -> LayoutDefinitions.getSymbols1Layout { currentMode = it }
                                KeyboardMode.SYMBOLS_2 -> LayoutDefinitions.getSymbols2Layout { currentMode = it }
                                KeyboardMode.NUMBERS -> LayoutDefinitions.getNumbersLayout { currentMode = it }
                            }
                        }

                        var lastShiftTapTime by remember { mutableStateOf(0L) }

                        KeyboardLayoutRenderer(
                            layoutSpec = layoutSpec,
                            connection = effectiveConnection,
                            isShiftActive = shiftState != ShiftState.OFF,
                            shiftState = shiftState,
                            onShiftTap = {
                                val now = System.currentTimeMillis()
                                val isDoubleTap = (now - lastShiftTapTime) < DOUBLE_TAP_WINDOW_MS
                                lastShiftTapTime = now

                                shiftState = if (isDoubleTap) {
                                    ShiftState.LOCKED
                                } else {
                                    when (shiftState) {
                                        ShiftState.OFF -> ShiftState.ONCE
                                        ShiftState.ONCE -> ShiftState.OFF
                                        ShiftState.LOCKED -> ShiftState.OFF
                                    }
                                }
                            },
                            onShiftLongPress = {
                                shiftState = when (shiftState) {
                                    ShiftState.OFF -> ShiftState.LOCKED
                                    ShiftState.ONCE -> ShiftState.LOCKED
                                    ShiftState.LOCKED -> ShiftState.OFF
                                }
                            },
                            fontSize = keyFontSizeSp,
                            iconSize = keyIconSize,
                            onMoveCursor = actions.onMoveCursor
                        )
                    }
                }
            }
        }
    }
}
