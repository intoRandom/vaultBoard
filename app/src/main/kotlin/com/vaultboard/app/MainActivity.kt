// app/src/main/kotlin/com/vaultboard/app/MainActivity.kt

package com.vaultboard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.AppEntryDecision
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.navigation.BottomNavBar
import com.vaultboard.coreui.navigation.MainDestination
import com.vaultboard.coreui.theme.VaultBoardTheme
import com.vaultboard.feature.auth.LoginScreen
import com.vaultboard.feature.contacts.contactsDestination
import com.vaultboard.feature.onboarding.OnboardingWizardScreen
import com.vaultboard.feature.onboarding.WizardController
import com.vaultboard.feature.settings.aboutDestination
import com.vaultboard.feature.settings.settingsDestination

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
        // Obligatorio desde targetSdk 35; se activa siempre para igualar el layout en API 31+.
        enableEdgeToEdge()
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
            VaultBoardTheme {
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

    fun showError(e: Exception) {
        state = MainState.Error(e.message ?: "Unknown error")
    }

    fun resolveEntry() = scope.launchCatching(onError = ::showError) {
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

    // En Ready, el Scaffold reparte los insets (la barra inferior dibuja bajo la de navegación).
    val insetsModifier = if (state is MainState.Ready) Modifier else Modifier.safeDrawingPadding()

    Box(modifier = Modifier.fillMaxSize().then(insetsModifier), contentAlignment = Alignment.Center) {
        when (val current = state) {
            is MainState.Loading -> LoadingBlock("Loading...")
            is MainState.Wizard ->
                OnboardingWizardScreen(
                    onCompleted = { level, passphrase, cipher ->
                        state = MainState.Loading
                        scope.launchCatching(onError = ::showError) {
                            val rawDbKey = wizardController.completeSetup(cipher, passphrase, level)
                            sessionVault.setLevel(level)
                            if (level == SecurityLevel.HIGH) {
                                // Never cached; use it once here to load initial data, then discard.
                                try {
                                    entryController.syncLevelAndLoadMainData(mainDataController, rawDbKey)
                                } finally {
                                    rawDbKey.fill(0)
                                }
                            } else {
                                sessionVault.adoptUnlockedDbKey(rawDbKey)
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
                    Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
                        destinations.first { it.id == selectedId }.content()
                    }
                }
            }
            is MainState.Error -> Box(modifier = Modifier.padding(24.dp)) {
                ErrorBlock(current.message, actionLabel = "Retry", onAction = { resolveEntry() })
            }
        }
    }
}
