// app/src/main/kotlin/com/securekeyboard/app/session/MainActivity.kt

package com.securekeyboard.app.session

import com.securekeyboard.coredomain.model.SecurityLevel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import com.securekeyboard.app.session.AboutScreen
import com.securekeyboard.app.session.ContactsScreen
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Scaffold
import com.securekeyboard.app.ui.components.BottomNavBar
import com.securekeyboard.app.ui.components.MainTab
import androidx.compose.foundation.layout.padding

private sealed class MainState {
    object Loading : MainState()
    object Wizard : MainState()
    data class NeedsPassphraseThenBiometric(val level: SecurityLevel) : MainState()
    object Ready : MainState()
    data class Error(val message: String) : MainState()
}

class MainActivity : ComponentActivity() {

    private lateinit var sessionVault: SessionVault
    private lateinit var sessionGuard: SessionGuard
    private lateinit var entryController: EntryController
    private lateinit var wizardController: WizardController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as SecureKeyboardApplication
        sessionVault = app.sessionVault
        sessionGuard = app.sessionGuard
        entryController = EntryController(applicationContext, sessionVault, app.secureDataAccess)
        wizardController = WizardController(applicationContext, app.secureDataAccess)

        setContent {
            com.securekeyboard.app.ui.theme.SecureKeyboardTheme {
                MainScreen(entryController, wizardController, sessionVault, sessionGuard)
            }
        }
    }

	override fun onResume() {
        super.onResume()
        // Doc: the two frontends (Main App / IME) never coexist — any switch invalidates
        // whichever session was active on the other side.
        sessionVault.registerHost(applicationContext.packageName)
    }
}

@Composable
private fun MainScreen(
    entryController: EntryController,
    wizardController: WizardController,
    sessionVault: SessionVault,
    sessionGuard: SessionGuard
) {
    var state by remember { mutableStateOf<MainState>(MainState.Loading) }
    val scope = rememberCoroutineScope()
    val isSessionActive by sessionVault.isSessionActive.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val mainDataController = remember {
        (context.applicationContext as SecureKeyboardApplication).mainDataController
    }

    suspend fun resolveEntry() {
        state = when (val decision = entryController.evaluateEntry()) {
            is AppEntryDecision.NeedsWizard -> MainState.Wizard
            is AppEntryDecision.NeedsPassphrase -> MainState.NeedsPassphraseThenBiometric(decision.level)
            is AppEntryDecision.ReadyForBiometricGate -> MainState.NeedsPassphraseThenBiometric(decision.level)
        }
    }

    // Initial resolution on launch.
    LaunchedEffect(Unit) { resolveEntry() }

    // Doc: on invalidation (timer or focus loss), simply restart the entry flow as if reopened —
    // no special-casing, no attempt to preserve prior context.
    LaunchedEffect(isSessionActive) {
        if (!isSessionActive && state is MainState.Ready) {
            resolveEntry()
        }
    }

    // Foreground timer only while the placeholder (Ready) screen is showing.
    DisposableEffect(state) {
        if (state is MainState.Ready) {
            sessionGuard.enterForegroundContext()
        }
        onDispose {}
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (val current = state) {
            is MainState.Loading -> Text("Loading...")
            is MainState.Wizard ->
                OnboardingWizardScreen(
                    onCompleted = { level, passphrase, cipher ->
                        scope.launch {
                            val rawDbKey = wizardController.completeSetup(cipher, passphrase, level)
                            sessionVault.setLevel(level)
                            if (level == SecurityLevel.HIGH) {
                                // Never cached; use it once here to load initial data, then discard.
                                entryController.syncLevelAndLoadMainData(mainDataController, rawDbKey)
                                rawDbKey?.fill(0)
                            } else {
                                rawDbKey?.let { sessionVault.adoptUnlockedDbKey(it) }
                                entryController.syncLevelAndLoadMainData(mainDataController, null)
                            }
                            state = MainState.Ready
                        }
                    }
                )
            is MainState.NeedsPassphraseThenBiometric ->
                    LoginScreen(
                            level = current.level,
                            entryController = entryController,
                            mainDataController = mainDataController,
                            sessionVault = sessionVault,
                            onUnlocked = { state = MainState.Ready }
                    )
            is MainState.Ready -> {
                var selectedTab by remember { mutableStateOf(MainTab.CONTACTS) }
                Scaffold(
                    bottomBar = { BottomNavBar(selectedTab, onTabSelected = { selectedTab = it }) }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        when (selectedTab) {
                            MainTab.CONTACTS -> ContactsScreen(
                                level = sessionVault.currentLevel ?: SecurityLevel.LOW,
                                entryController = entryController,
                                handshakeController = remember {
                                    com.securekeyboard.app.ui.qr.HandshakeCompletionController(
                                        (context.applicationContext as SecureKeyboardApplication).secureDataAccess
                                    )
                                },
                                mainDataController = mainDataController,
                            )
                            MainTab.SETTINGS -> SettingsScreen(
                                entryController = entryController,
                                sessionVault = sessionVault
                            )
                            MainTab.ABOUT -> AboutScreen()
                        }
                    }
                }
            }
            is MainState.Error -> Text(current.message)
        }
    }
}