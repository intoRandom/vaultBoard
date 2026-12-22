// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/keyboard/KeyboardView.kt

package com.vaultboard.feature.ime.keyboard

import androidx.compose.foundation.background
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
import com.vaultboard.feature.ime.clipboard.ClipboardPanelView
import com.vaultboard.feature.ime.keyboard.keys.KeyboardLayoutRenderer
import com.vaultboard.feature.ime.keyboard.keys.TopActionRow
import com.vaultboard.feature.ime.keyboard.layout.LayoutDefinitions
import com.vaultboard.feature.ime.keyboard.layout.ShiftState

private const val PANEL_HEIGHT_PERCENT_OF_SCREEN = 0.33f
private val PANEL_HEIGHT_MIN = 220.dp
private val PANEL_HEIGHT_MAX = 320.dp
private val MIN_KEY_FONT_SIZE = 14.sp
private val MAX_KEY_FONT_SIZE = 20.sp
private const val DOUBLE_TAP_WINDOW_MS = 300L

/** Acciones que el teclado dispara hacia el Service. */
class KeyboardActions(
    /** null oculta el botón (dentro de las pantallas de vaultBoard). */
    val onOpenCryptoPanel: (() -> Unit)?,
    val onOpenClipboard: () -> Unit,
    val onOpenMainApp: (() -> Unit)?,
    /** Hay un mensaje cifrado que no se pudo insertar solo; null si no hay ninguno. */
    val onPasteEncrypted: (() -> Unit)?,
    val onMoveCursor: (deltaChars: Int) -> Unit
)

/** Lo que muestra el panel del clipboard propio. */
class ClipboardPanelData(
    val currentValue: String?,
    val historyEntries: List<String>,
    val onEntrySelected: () -> Unit
)

@Composable
fun KeyboardView(
    connection: KeyboardInputConnection,
    mode: KeyboardMode,
    resetSignal: Int,
    panelDisplay: PanelDisplay,
    actions: KeyboardActions,
    clipboard: ClipboardPanelData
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

    val density = LocalDensity.current
    val keyFontSizeSp = remember(panelHeight, density) {
        with(density) {
            (panelHeight / 8)
                .coerceIn(MIN_KEY_FONT_SIZE.toDp(), MAX_KEY_FONT_SIZE.toDp())
                .toSp()
        }
    }
    val keyIconSize = remember(panelHeight) { panelHeight / 10 }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(panelHeight)
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(panelHeight)
                .padding(4.dp)
        ) {
            TopActionRow(
                onOpenCryptoPanel = actions.onOpenCryptoPanel,
                onOpenClipboard = actions.onOpenClipboard,
                onOpenMainApp = actions.onOpenMainApp,
                onPasteEncrypted = actions.onPasteEncrypted
            )

            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (panelDisplay) {
                    PanelDisplay.CLIPBOARD -> ClipboardPanelView(
                        currentValue = clipboard.currentValue,
                        historyEntries = clipboard.historyEntries,
                        connection = connection,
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
                            connection = connection,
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
