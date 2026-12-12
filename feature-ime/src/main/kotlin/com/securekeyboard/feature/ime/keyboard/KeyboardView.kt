// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/keyboard/KeyboardView.kt

package com.securekeyboard.feature.ime.keyboard

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.ui.AuthBlockResult
import com.securekeyboard.coresession.vault.SessionVault
import com.securekeyboard.feature.ime.clipboard.ClipboardPanelView
import com.securekeyboard.feature.ime.cryptopanel.CryptoPanelHost
import com.securekeyboard.feature.ime.cryptopanel.CryptoPanelState
import com.securekeyboard.feature.ime.service.CryptoPanelUiState

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.AppRegistration
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.KeyboardControlKey
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.MailLock
import androidx.compose.material.icons.filled.SpaceBar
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val PANEL_HEIGHT_PERCENT_OF_SCREEN = 0.33f
private val PANEL_HEIGHT_MIN = 220.dp
private val PANEL_HEIGHT_MAX = 320.dp
private val MIN_KEY_FONT_SIZE = 14.sp
private val MAX_KEY_FONT_SIZE = 20.sp
private const val SPACE_DRAG_DIVISOR = 12
private const val BACKSPACE_REPEAT_INITIAL_DELAY_MS = 400L
private const val BACKSPACE_REPEAT_INTERVAL_MS = 60L
private const val DOUBLE_TAP_WINDOW_MS = 300L

enum class ShiftState { OFF, ONCE, LOCKED }

// --- Modelos de Datos para el Layout Unificado ---
sealed interface KeySpec {
    val weight: Float

    data class TextKey(
        val label: String,
        val uppercaseLabel: String = label.uppercase(),
        override val weight: Float = 1f,
        val isFunctionKey: Boolean = false,
        val onClick: (connection: KeyboardInputConnection) -> Unit
    ) : KeySpec

    data class IconKey(
        val icon: ImageVector,
        val contentDescription: String,
        override val weight: Float = 1.5f,
        val isFunctionKey: Boolean = true,
        val onClick: (connection: KeyboardInputConnection) -> Unit
    ) : KeySpec

    data class Backspace(override val weight: Float = 1.5f) : KeySpec
    data class Space(override val weight: Float = 4f) : KeySpec
    data class Shift(override val weight: Float = 1.5f) : KeySpec
}

private data class KeyRowSpec(
    val keys: List<KeySpec>,
    val horizontalPadding: Dp = 0.dp
)

// --- Archivo de Configuración de Layouts ---
private object LayoutDefinitions {

    /**
     * Letters need shift-aware behavior: the label shown depends on live
     * shift state (read at render time via isShiftActive in the renderer),
     * but the character actually inserted must also be resolved at CLICK
     * time (getShiftState), not baked in when the layout list was built —
     * otherwise shift toggles stop affecting already-built onClick closures.
     */
    fun getLettersLayout(
        getShiftState: () -> ShiftState,
        onKeyPressed: () -> Unit,
        onModeChange: (KeyboardMode) -> Unit
    ): List<KeyRowSpec> {
        fun letterKey(char: String) = KeySpec.TextKey(char) { conn ->
            val toInsert = if (getShiftState() != ShiftState.OFF) char.uppercase() else char
            conn.commitText(toInsert)
            onKeyPressed()
        }

        return listOf(
            KeyRowSpec(KeyLayouts.LETTERS_ROW_1.map { letterKey(it) }),
            KeyRowSpec(KeyLayouts.LETTERS_ROW_2.map { letterKey(it) }, horizontalPadding = 16.dp),
            KeyRowSpec(
                buildList {
                    add(KeySpec.Shift())
                    addAll(KeyLayouts.LETTERS_ROW_3.map { letterKey(it) })
                    add(KeySpec.Backspace())
                }
            ),
            KeyRowSpec(
                listOf(
                    KeySpec.TextKey("1!?", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) },
                    KeySpec.TextKey(",") { it.commitText(",") },
                    KeySpec.Space(weight = 4f),
                    KeySpec.TextKey(".") { it.commitText(".") },
                    KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", weight = 1.5f) { it.sendEnter() }
                )
            )
        )
    }

    fun getSymbols1Layout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(KeyLayouts.SYMBOLS_1_ROW_1.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(KeyLayouts.SYMBOLS_1_ROW_2.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(
            buildList {
                add(KeySpec.TextKey("=\\<", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_2) })
                addAll(KeyLayouts.SYMBOLS_1_ROW_3.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } })
                add(KeySpec.Backspace())
            }
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey(",") { it.commitText(",") },
                KeySpec.TextKey("123", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.NUMBERS) },
                KeySpec.Space(weight = 3f),
                KeySpec.TextKey(".") { it.commitText(".") },
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", weight = 1f) { it.sendEnter() }
            )
        )
    )

    fun getSymbols2Layout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(KeyLayouts.SYMBOLS_2_ROW_1.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(KeyLayouts.SYMBOLS_2_ROW_2.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } }),
        KeyRowSpec(
            buildList {
                add(KeySpec.TextKey("1!?", weight = 1.5f, isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) })
                addAll(KeyLayouts.SYMBOLS_2_ROW_3.map { KeySpec.TextKey(it) { conn -> conn.commitText(it) } })
                add(KeySpec.Backspace())
            }
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey("<") { it.commitText("<") },
                KeySpec.TextKey("123", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.NUMBERS) },
                KeySpec.Space(weight = 3f),
                KeySpec.TextKey(">") { it.commitText(">") },
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", weight = 1f) { it.sendEnter() }
            )
        )
    )

    fun getNumbersLayout(onModeChange: (KeyboardMode) -> Unit): List<KeyRowSpec> = listOf(
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("+") { it.commitText("+") },
                KeySpec.TextKey("-") { it.commitText("-") },
                KeySpec.TextKey("1") { it.commitText("1") },
                KeySpec.TextKey("2") { it.commitText("2") },
                KeySpec.TextKey("3") { it.commitText("3") },
                KeySpec.TextKey(",") { it.commitText(",") }
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("*") { it.commitText("*") },
                KeySpec.TextKey("/") { it.commitText("/") },
                KeySpec.TextKey("4") { it.commitText("4") },
                KeySpec.TextKey("5") { it.commitText("5") },
                KeySpec.TextKey("6") { it.commitText("6") },
                KeySpec.TextKey(".") { it.commitText(".") }
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("1!?", isFunctionKey = true) { onModeChange(KeyboardMode.SYMBOLS_1) },
                KeySpec.TextKey("%") { it.commitText("%") },
                KeySpec.TextKey("7") { it.commitText("7") },
                KeySpec.TextKey("8") { it.commitText("8") },
                KeySpec.TextKey("9") { it.commitText("9") },
                KeySpec.Backspace(weight = 1f)
            )
        ),
        KeyRowSpec(
            listOf(
                KeySpec.TextKey("ABC", weight = 1.2f, isFunctionKey = true) { onModeChange(KeyboardMode.LETTERS) },
                KeySpec.TextKey("=") { it.commitText("=") },
                KeySpec.TextKey("0") { it.commitText("0") },
                KeySpec.Space(weight = 2.5f),
                KeySpec.IconKey(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", weight = 1.2f) { it.sendEnter() }
            )
        )
    )
}

// --- Componente Raíz ---
@Composable
fun KeyboardView(
    connection: KeyboardInputConnection,
    onOpenCryptoPanel: () -> Unit,
    onOpenClipboard: () -> Unit,
    onOpenMainApp: () -> Unit,
    onMoveCursor: (deltaChars: Int) -> Unit,
    mode: KeyboardMode,
    resetSignal: Int,
    panelDisplay: PanelDisplay,
    clipboardCurrentValue: String?,
    clipboardHistoryEntries: List<String>,
    onClipboardEntrySelected: () -> Unit,
    cryptoLevel: com.securekeyboard.coredomain.model.SecurityLevel?,
    cryptoUiState: CryptoPanelUiState,
    showCrypto: Boolean,
    cryptoPassphrase: String,
    onCryptoPassphraseChange: (String) -> Unit,
    cryptoMessageInput: String,
    onCryptoMessageChange: (String) -> Unit,
    composingPresetContactId: Long?,
    contacts: List<com.securekeyboard.coredomain.model.ContactSummary>,
    onEncryptAndSend: (Long, String) -> Unit,
    onReply: (com.securekeyboard.coredomain.model.Contact) -> Unit,
    onExit: () -> Unit,
    onCloseCryptoPanel: () -> Unit,
    entryController: EntryController,
    onCryptoAuthReady: (AuthBlockResult.Ready) -> Unit,
    onCryptoAuthError: (String) -> Unit,
    onCryptoRetry: () -> Unit,
    sessionVault: SessionVault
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

    // Doc: while crypto panel is open, physical key/clipboard taps target the panel's own field,
    // never the host — and are silently ignored if no editable field is active there.
	val effectiveConnection = if (showCrypto) {
        remember(cryptoPassphrase, cryptoMessageInput, cryptoUiState) {
            object : KeyboardInputConnection {
                override fun commitText(text: String) {
                    when (cryptoUiState) {
                        is CryptoPanelUiState.Idle -> onCryptoPassphraseChange(cryptoPassphrase + text)
                        is CryptoPanelUiState.Unlocked ->
                            if (cryptoUiState.panelState is CryptoPanelState.Init) {
                                onCryptoMessageChange(cryptoMessageInput + text)
                            }
                        else -> {}
                    }
                }
                override fun deleteBackward() {
                    when (cryptoUiState) {
                        is CryptoPanelUiState.Idle ->
                            if (cryptoPassphrase.isNotEmpty()) onCryptoPassphraseChange(cryptoPassphrase.dropLast(1))
                        is CryptoPanelUiState.Unlocked ->
                            if (cryptoUiState.panelState is CryptoPanelState.Init && cryptoMessageInput.isNotEmpty()) {
                                onCryptoMessageChange(cryptoMessageInput.dropLast(1))
                            }
                        else -> {}
                    }
                }
                override fun sendEnter() {
                    when (cryptoUiState) {
                        is CryptoPanelUiState.Idle -> onCryptoPassphraseChange(cryptoPassphrase + "\n")
                        is CryptoPanelUiState.Unlocked ->
                            if (cryptoUiState.panelState is CryptoPanelState.Init) {
                                onCryptoMessageChange(cryptoMessageInput + "\n")
                            }
                        else -> {}
                    }
                }
            }
        }
    } else {
        connection
    }

    val density = LocalDensity.current
    val keyFontSizeSp = remember(panelHeight, density) {
        with(density) {
            (panelHeight / 8)
                .coerceIn(MIN_KEY_FONT_SIZE.toDp(), MAX_KEY_FONT_SIZE.toDp())
                .toSp()
        }
    }
    val keyIconSize = remember(panelHeight) { panelHeight / 10 }

	val totalHeight = if (showCrypto) (screenHeightDp * 0.85f).dp else panelHeight

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(MaterialTheme.colorScheme.surface)
    ) {
        if (showCrypto) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                CryptoPanelHost(
                    level = cryptoLevel,
                    uiState = cryptoUiState,
                    entryController = entryController,
                    cryptoPassphrase = cryptoPassphrase,
                    onCryptoPassphraseChange = onCryptoPassphraseChange,
                    cryptoMessageInput = cryptoMessageInput,
                    onCryptoMessageChange = onCryptoMessageChange,
                    composingPresetContactId = composingPresetContactId,
                    contacts = contacts,
                    onEncryptAndSend = onEncryptAndSend,
                    onReply = onReply,
                    onExit = onExit,
                    onAuthReady = onCryptoAuthReady,
                    onAuthError = onCryptoAuthError,
                    onRetry = onCryptoRetry,
                    onClose = onCloseCryptoPanel
                )
            }
        }

		Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(panelHeight)
                .padding(4.dp)
        ) {
            TopActionRow(
                onOpenCryptoPanel = onOpenCryptoPanel,
                onOpenClipboard = onOpenClipboard,
                onOpenMainApp = onOpenMainApp
            )

            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (panelDisplay) {
                    PanelDisplay.CLIPBOARD -> ClipboardPanelView(
                        currentValue = clipboardCurrentValue,
                        historyEntries = clipboardHistoryEntries,
                        connection = effectiveConnection,
                        onEntrySelected = onClipboardEntrySelected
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
							onMoveCursor = onMoveCursor
						)
					}
                }
            }
        }

        
    }
}

// --- Renderer Genérico de Filas y Teclas ---
@Composable
private fun KeyboardLayoutRenderer(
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
                                contentDescription = keySpec.contentDescription,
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
private fun TopActionRow(
    onOpenCryptoPanel: () -> Unit,
    onOpenClipboard: () -> Unit,
    onOpenMainApp: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconActionKey(Icons.Filled.ContentPaste, "Clipboard", onOpenClipboard)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconActionKey(Icons.Filled.AppRegistration, "Main App", onOpenMainApp)
            IconActionKey(Icons.Filled.MailLock, "Panel cripto", onOpenCryptoPanel)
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
                contentDescription = "Mayúsculas: $state",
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
                contentDescription = "Borrar",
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
                contentDescription = "Espacio",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}