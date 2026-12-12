// app/src/main/kotlin/com/securekeyboard/app/MainActivity.kt

package com.securekeyboard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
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
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coresession.SessionComponents
import com.securekeyboard.coresession.auth.AppEntryDecision
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.sessionComponents
import com.securekeyboard.coreui.navigation.BottomNavBar
import com.securekeyboard.coreui.navigation.MainDestination
import com.securekeyboard.coreui.theme.SecureKeyboardTheme
import com.securekeyboard.feature.auth.LoginScreen
import com.securekeyboard.feature.contacts.contactsDestination
import com.securekeyboard.feature.onboarding.OnboardingWizardScreen
import com.securekeyboard.feature.onboarding.WizardController
import com.securekeyboard.feature.settings.aboutDestination
import com.securekeyboard.feature.settings.settingsDestination
import kotlinx.coroutines.launch

private sealed class MainState {
    object Loading : MainState()
    object Wizard : MainState()
    data class NeedsPassphraseThenBiometric(val level: SecurityLevel) : MainState()
    object Ready : MainState()
    data class Error(val message: String) : MainState()
}

/**
 * Shell de la Main App: resuelve el flujo de entrada (wizard / login) y, ya desbloqueada, muestra
 * los destinos que aportan las features. Para agregar una sección nueva basta con sumar su
 * MainDestination a [destinations].
 */
class MainActivity : ComponentActivity() {

    private lateinit var session: SessionComponents
    private lateinit var entryController: EntryController
    private lateinit var wizardController: WizardController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        session = sessionComponents
        entryController = session.newEntryController()
        wizardController = WizardController(applicationContext, session.secureDataAccess)

        val destinations: List<MainDestination> = listOf(
            contactsDestination(session, entryController),
            settingsDestination(session, entryController),
            aboutDestination(BuildConfig.VERSION_NAME)
        )

        setContent {
            SecureKeyboardTheme {
                MainScreen(session, entryController, wizardController, destinations)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Doc: the two frontends (Main App / IME) never coexist — any switch invalidates
        // whichever session was active on the other side.
        session.sessionVault.registerHost(applicationContext.packageName)
    }
}

@Composable
private fun MainScreen(
    session: SessionComponents,
    entryController: EntryController,
    wizardController: WizardController,
    destinations: List<MainDestination>
) {
    val sessionVault = session.sessionVault
    val mainDataController = session.mainDataController
    var state by remember { mutableStateOf<MainState>(MainState.Loading) }
    val scope = rememberCoroutineScope()
    val isSessionActive by sessionVault.isSessionActive.collectAsState()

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

    // Foreground timer only while the unlocked (Ready) screens are showing.
    DisposableEffect(state) {
        if (state is MainState.Ready) {
            session.sessionGuard.enterForegroundContext()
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
                var selectedId by remember { mutableStateOf(destinations.first().id) }
                Scaffold(
                    bottomBar = { BottomNavBar(destinations, selectedId, onSelected = { selectedId = it }) }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        destinations.first { it.id == selectedId }.content()
                    }
                }
            }
            is MainState.Error -> Text(current.message)
        }
    }
}
