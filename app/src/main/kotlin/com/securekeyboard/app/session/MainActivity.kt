// app/src/main/kotlin/com/securekeyboard/app/session/MainActivity.kt

package com.securekeyboard.app.session

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import com.securekeyboard.app.ui.theme.SecureKeyboardTheme
import com.securekeyboard.app.session.OnboardingWizardScreen

private sealed class MainState {
    object Loading : MainState()
    object Wizard : MainState()
    data class NeedsPassphraseThenBiometric(val level: SecurityLevel) : MainState()
    object Ready : MainState()
    data class Error(val message: String) : MainState()
}

class MainActivity : ComponentActivity() {

    private lateinit var sessionVault: SessionVault
    private lateinit var unlockController: AppUnlockController
    private lateinit var wizardController: WizardController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Level unknown yet at construction time; SessionVault requires one, so default to LOW
        // and let changeLevel() correct it once evaluateEntry()/wizard resolve the real value.
        sessionVault = SessionVault(level = SecurityLevel.LOW)
        unlockController = AppUnlockController(applicationContext, sessionVault)
        wizardController = WizardController(applicationContext)

        setContent {
            SecureKeyboardTheme { MainScreen(unlockController, wizardController, sessionVault) }
        }
    }
}

@Composable
private fun MainScreen(
        unlockController: AppUnlockController,
        wizardController: WizardController,
        sessionVault: SessionVault
) {
    var state by remember { mutableStateOf<MainState>(MainState.Loading) }
	val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) {
        state =
                when (val decision = unlockController.evaluateEntry()) {
                    is AppEntryDecision.NeedsWizard -> MainState.Wizard
                    is AppEntryDecision.NeedsPassphrase ->
                            MainState.NeedsPassphraseThenBiometric(decision.level)
                    is AppEntryDecision.ReadyForBiometricGate ->
                            MainState.NeedsPassphraseThenBiometric(decision.level)
                }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (val current = state) {
            is MainState.Loading -> Text("Cargando...")
            is MainState.Wizard ->
                OnboardingWizardScreen(
                    onCompleted = { level, passphrase, cipher ->
                        scope.launch {
                            val rawDbKey = wizardController.completeSetup(cipher, passphrase, level)
                            sessionVault.changeLevel(level)
                            rawDbKey?.let { sessionVault.adoptUnlockedDbKey(it) }
                            state = MainState.Ready
                        }
                    }
                )
            is MainState.NeedsPassphraseThenBiometric ->
                    LoginScreen(
                            level = current.level,
                            unlockController = unlockController,
                            sessionVault = sessionVault,
                            onUnlocked = { state = MainState.Ready }
                    )
            is MainState.Ready -> Text("Bienvenido")
            is MainState.Error -> Text(current.message)
        }
    }
}
