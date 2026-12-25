// app/src/main/kotlin/com/vaultboard/app/MainActivity.kt

package com.vaultboard.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.VaultSender
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.AppEntryDecision
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.auth.SecurityController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.keyboard.KeyboardGate
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated
import com.vaultboard.coresession.lifecycle.SecureActivity
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.FullScreenHost
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.navigation.BottomNavBar
import com.vaultboard.coreui.navigation.MainDestination
import com.vaultboard.coreui.theme.VaultBoardTheme
import com.vaultboard.feature.auth.LoginScreen
import com.vaultboard.feature.contacts.contactsDestination
import com.vaultboard.feature.onboarding.OnboardingWizardScreen
import com.vaultboard.feature.settings.aboutDestination
import com.vaultboard.feature.settings.settingsDestination
import com.vaultboard.feature.vault.IncomingFile
import com.vaultboard.feature.vault.VAULT_DESTINATION_ID
import com.vaultboard.feature.vault.vaultDestination
import kotlinx.coroutines.Job

private sealed class MainState {
    object Loading : MainState()
    object Wizard : MainState()
    data class NeedsPassphraseThenBiometric(val level: SecurityLevel) : MainState()
    object Ready : MainState()
    data class Error(@param:StringRes val message: Int) : MainState()
}

/** Sección visible. Conecta features que no se conocen entre sí (contactos → vault). */
private class MainNavigation {
    /** null = la primera. */
    var selectedId by mutableStateOf<String?>(null)
        private set
    var vaultSender by mutableStateOf<VaultSender?>(null)
        private set

    fun select(id: String?) {
        selectedId = id
        vaultSender = null
    }

    fun openVault(sender: VaultSender) {
        selectedId = VAULT_DESTINATION_ID
        vaultSender = sender
    }
}

/**
 * Shell de la Main App: resuelve el flujo de entrada (wizard / login) y, ya desbloqueada, muestra
 * los destinos que aportan las features. Para agregar una sección nueva basta con sumar su
 * MainDestination a [destinations].
 */
class MainActivity : SecureActivity() {

    private lateinit var session: SessionComponents
    private lateinit var entryController: EntryController
    private lateinit var securityController: SecurityController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        session = sessionComponents
        entryController = session.newEntryController()
        securityController = session.newSecurityController()

        val navigation = MainNavigation()
        val destinations: List<MainDestination> = listOf(
            contactsDestination(session, entryController, onViewSaved = {
                navigation.openVault(VaultSender(it.id, it.name, it.verified))
            }),
            vaultDestination(session, entryController, requestedSender = { navigation.vaultSender }),
            settingsDestination(session, entryController),
            aboutDestination(BuildConfig.VERSION_NAME)
        )

        setContent {
            VaultBoardTheme {
                KeyboardGate { MainScreen(session, entryController, securityController, destinations, navigation) }
            }
        }
    }

    override fun onLock(reason: LockReason) = session.sessionVault.releaseHost(packageName, reason)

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
    securityController: SecurityController,
    destinations: List<MainDestination>,
    navigation: MainNavigation
) {
    val sessionVault = session.sessionVault
    val mainDataController = session.mainDataController
    var state by remember { mutableStateOf<MainState>(MainState.Loading) }
    val scope = rememberCoroutineScope()
    // Identifica cada paso por la entrada: lo que termine tras una invalidación ya no cuenta.
    var entryAttempt by remember { mutableIntStateOf(0) }
    /** Motivo del último bloqueo estando desbloqueada; null hasta entonces. */
    var lockReason by remember { mutableStateOf<LockReason?>(null) }
    var settingUp by remember { mutableStateOf(false) }
    var entryJob by remember { mutableStateOf<Job?>(null) }

    fun showError(e: Exception) {
        state = MainState.Error(e.userMessage())
    }

    fun resolveEntry() {
        entryJob?.cancel()
        // Si ya se pide el desbloqueo, se queda a la vista mientras se comprueba.
        if (state !is MainState.NeedsPassphraseThenBiometric) state = MainState.Loading
        entryJob = scope.launchCatching(onError = ::showError) {
            session.sessionGuard.expireIfDue()
            state = if (sessionVault.isSessionActive.value) {
                MainState.Ready // la actividad se recreó con la sesión de la Main App aún abierta
            } else when (val decision = entryController.evaluateEntry()) {
                is AppEntryDecision.NeedsWizard -> MainState.Wizard
                is AppEntryDecision.NeedsPassphrase -> MainState.NeedsPassphraseThenBiometric(decision.level)
                is AppEntryDecision.ReadyForBiometricGate -> MainState.NeedsPassphraseThenBiometric(decision.level)
            }
        }
    }

    // Initial resolution on launch.
    LaunchedEffect(Unit) { resolveEntry() }

    // Doc: on invalidation (timer or focus loss), simply restart the entry flow as if reopened —
    // no special-casing, no attempt to preserve prior context.
    OnSessionInvalidated { reason ->
        entryAttempt++
        // Ya bloqueada, otro aviso (p. ej. apagar la pantalla) no cambia por qué se bloqueó.
        if (state is MainState.Ready) {
            lockReason = reason
            // Directo al desbloqueo, sin pasar por la carga. Tras cambiar la seguridad, el nivel puede ser otro.
            val level = sessionVault.currentLevel
            if (level != null && reason != LockReason.SECURITY_CHANGED) {
                state = MainState.NeedsPassphraseThenBiometric(level)
            }
        }
        navigation.select(null)
        // Con la configuración inicial a medias, el wizard volvería a empezar sobre ella.
        if (!settingUp) resolveEntry()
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
            is MainState.Loading -> LoadingBlock(stringResource(R.string.loading))
            is MainState.Wizard ->
                OnboardingWizardScreen(
                    onCompleted = { level, passphrase, cipher ->
                        val attempt = entryAttempt
                        val startedAt = sessionVault.lockCount
                        state = MainState.Loading
                        settingUp = true
                        scope.launchCatching(onError = {
                            settingUp = false
                            showError(it)
                        }) {
                            val rawDbKey = securityController.setUp(cipher, passphrase, level)
                            sessionVault.setLevel(level)
                            var unlocked = true
                            if (level == SecurityLevel.HIGH) {
                                // Never cached; use it once here to load initial data, then discard.
                                try {
                                    entryController.syncLevelAndLoadMainData(mainDataController, rawDbKey)
                                } finally {
                                    rawDbKey.fill(0)
                                }
                            } else {
                                unlocked = sessionVault.adoptUnlockedDbKey(rawDbKey, startedAt)
                                if (unlocked) entryController.syncLevelAndLoadMainData(mainDataController, null)
                            }
                            settingUp = false
                            // Se salió de la app durante la configuración: queda hecha, pero bloqueada.
                            if (unlocked && attempt == entryAttempt) state = MainState.Ready
                            else sessionVault.invalidate(LockReason.LEFT_APP)
                        }
                    }
                )
            is MainState.NeedsPassphraseThenBiometric -> {
                val attempt = entryAttempt
                key(attempt) { // formulario vacío en cada intento
                    LoginScreen(
                        level = current.level,
                        lockReason = lockReason,
                        entryController = entryController,
                        mainDataController = mainDataController,
                        sessionVault = sessionVault,
                        onUnlocked = { if (attempt == entryAttempt) state = MainState.Ready }
                    )
                }
            }
            is MainState.Ready -> {
                val incomingFile by IncomingFile.pending.collectAsState()
                LaunchedEffect(incomingFile) {
                    if (incomingFile != null && navigation.selectedId != VAULT_DESTINATION_ID) {
                        navigation.select(VAULT_DESTINATION_ID)
                    }
                }
                val selectedId = navigation.selectedId ?: destinations.first().id
                FullScreenHost {
                    Scaffold(
                        bottomBar = { BottomNavBar(destinations, selectedId, onSelected = navigation::select) }
                    ) { padding ->
                        Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
                            destinations.first { it.id == selectedId }.content()
                        }
                    }
                }
            }
            is MainState.Error -> Box(modifier = Modifier.padding(24.dp)) {
                ErrorBlock(stringResource(current.message), actionLabel = stringResource(R.string.action_retry), onAction = { resolveEntry() })
            }
        }
    }
}
