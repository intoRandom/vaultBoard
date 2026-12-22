// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/keyboard/keys/Keys.kt

package com.vaultboard.feature.ime.keyboard.keys

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.AppRegistration
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.KeyboardControlKey
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.MailLock
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.vaultboard.corei18n.R
import com.vaultboard.feature.ime.keyboard.KeyboardInputConnection
import com.vaultboard.feature.ime.keyboard.layout.KeyRowSpec
import com.vaultboard.feature.ime.keyboard.layout.KeySpec
import com.vaultboard.feature.ime.keyboard.layout.ShiftState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val SPACE_DRAG_DIVISOR = 12
private const val BACKSPACE_REPEAT_INITIAL_DELAY_MS = 400L
private const val BACKSPACE_REPEAT_INTERVAL_MS = 60L

// --- Renderer Genérico de Filas y Teclas ---
@Composable
internal fun KeyboardLayoutRenderer(
    layoutSpec: List<KeyRowSpec>,
    connection: KeyboardInputConnection,
    isShiftActive: Boolean,
    shiftState: ShiftState,
    onShiftTap: () -> Unit,
    onShiftLongPress: () -> Unit,
    fontSize: TextUnit,
    iconSize: Dp,
    onMoveCursor: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        layoutSpec.forEach { rowSpec ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = rowSpec.horizontalPadding)
            ) {
                rowSpec.keys.forEach { keySpec ->
                    val modifier = Modifier.weight(keySpec.weight)
                    when (keySpec) {
                        is KeySpec.TextKey -> {
                            val label = if (isShiftActive) keySpec.uppercaseLabel else keySpec.label
                            KeyButton(
                                label = label,
                                fontSize = fontSize,
                                onClick = { keySpec.onClick(connection) },
                                modifier = modifier,
                                isFunctionKey = keySpec.isFunctionKey
                            )
                        }
                        is KeySpec.IconKey -> {
                            IconKeyButton(
                                icon = keySpec.icon,
                                contentDescription = stringResource(keySpec.contentDescription),
                                iconSize = iconSize,
                                onClick = { keySpec.onClick(connection) },
                                modifier = modifier,
                                isFunctionKey = keySpec.isFunctionKey
                            )
                        }
                        is KeySpec.Backspace -> BackspaceKey(
                            connection = connection,
                            iconSize = iconSize,
                            modifier = modifier
                        )
                        is KeySpec.Space -> SpaceKey(
                            connection = connection,
                            onMoveCursor = onMoveCursor,
                            modifier = modifier
                        )
                        is KeySpec.Shift -> ShiftKey(
                            state = shiftState,
                            iconSize = iconSize,
                            onTap = onShiftTap,
                            onLongPress = onShiftLongPress,
                            modifier = modifier
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TopActionRow(
    onOpenCryptoPanel: (() -> Unit)?,
    onOpenClipboard: () -> Unit,
    onOpenMainApp: (() -> Unit)?,
    onPasteEncrypted: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconActionKey(Icons.Filled.ContentPaste, stringResource(R.string.keyboard_clipboard), onOpenClipboard)
        }
        if (onPasteEncrypted != null) {
            FilledTonalButton(onClick = onPasteEncrypted, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text(stringResource(R.string.keyboard_paste_encrypted), maxLines = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (onOpenMainApp != null) {
                IconActionKey(Icons.Filled.AppRegistration, stringResource(R.string.keyboard_open_app), onOpenMainApp)
            }
            if (onOpenCryptoPanel != null) {
                IconActionKey(Icons.Filled.MailLock, stringResource(R.string.keyboard_open_panel), onOpenCryptoPanel)
            }
        }
    }
}

@Composable
private fun IconActionKey(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier.size(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .size(24.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onClick() })
                }
        )
    }
}

@Composable
private fun KeyButton(
    label: String,
    fontSize: TextUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFunctionKey: Boolean = false
) {
    Surface(
        modifier = modifier.fillMaxHeight().padding(2.dp),
        shape = RoundedCornerShape(6.dp),
        color = if (isFunctionKey) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = TextStyle(fontSize = fontSize),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun IconKeyButton(
    icon: ImageVector,
    contentDescription: String,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFunctionKey: Boolean = true
) {
    Surface(
        modifier = modifier.fillMaxHeight().padding(2.dp),
        shape = RoundedCornerShape(6.dp),
        color = if (isFunctionKey) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Shift key with 3-state cycle (doc): single tap toggles OFF<->ONCE (and
 * LOCKED->OFF); double-tap or long-press jumps straight to LOCKED.
 */
@Composable
private fun ShiftKey(
    state: ShiftState,
    iconSize: Dp,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (state) {
        ShiftState.OFF -> Icons.Filled.KeyboardControlKey
        ShiftState.ONCE -> Icons.Filled.KeyboardDoubleArrowUp
        ShiftState.LOCKED -> Icons.Filled.KeyboardCapslock
    }

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(2.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            },
        shape = RoundedCornerShape(6.dp),
        color = if (state == ShiftState.OFF) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primaryContainer
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(
                    when (state) {
                        ShiftState.OFF -> R.string.keyboard_shift_off
                        ShiftState.ONCE -> R.string.keyboard_shift_once
                        ShiftState.LOCKED -> R.string.keyboard_shift_locked
                    }
                ),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun BackspaceKey(
    connection: KeyboardInputConnection,
    iconSize: Dp,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }

    LaunchedEffect(isPressed) {
        if (isPressed) {
            connection.deleteBackward()
            delay(BACKSPACE_REPEAT_INITIAL_DELAY_MS)
            while (isActive && isPressed) {
                connection.deleteBackward()
                delay(BACKSPACE_REPEAT_INTERVAL_MS)
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(2.dp)
            .pointerInput(Unit) {
                detectPress(onPress = { isPressed = true }, onRelease = { isPressed = false })
            },
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = stringResource(R.string.keyboard_delete),
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectPress(
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    awaitEachGesture {
        awaitFirstDown()
        onPress()
        waitForUpOrCancellation()
        onRelease()
    }
}

@Composable
private fun SpaceKey(
    connection: KeyboardInputConnection,
    onMoveCursor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var accumulatedDrag = 0f
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(2.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { accumulatedDrag = 0f }) { _, dragAmount ->
                    accumulatedDrag += dragAmount
                    if (kotlin.math.abs(accumulatedDrag) >= SPACE_DRAG_DIVISOR) {
                        onMoveCursor(if (accumulatedDrag > 0) 1 else -1)
                        accumulatedDrag = 0f
                    }
                }
            },
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        onClick = { connection.commitText(" ") }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.SpaceBar,
                contentDescription = stringResource(R.string.keyboard_space),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
