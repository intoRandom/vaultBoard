// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelActivity.kt

package com.vaultboard.feature.cryptopanel

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coresession.keyboard.KeyboardGate
import com.vaultboard.coresession.lifecycle.installSecureScreen
import com.vaultboard.coreui.theme.VaultBoardTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Pantalla completa del panel cripto, independiente del teclado. Se cierra (y olvida todo) al pasar
 * a segundo plano; una rotación no la cierra (ver [installSecureScreen]).
 */
class CryptoPanelActivity : ComponentActivity() {

    private val viewModel: CryptoPanelViewModel by viewModels { CryptoPanelViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installSecureScreen(onBackground = { viewModel.close() })
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        CryptoPanel.isOpen = true
        viewModel.hostPackage = intent.getStringExtra(EXTRA_HOST_PACKAGE)

        lifecycleScope.launch {
            viewModel.closed.first { it }
            finish()
        }
        setContent {
            VaultBoardTheme {
                KeyboardGate {
                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        CryptoPanelScreen(viewModel, onOpenMainApp = ::openMainApp)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.hostPackage = intent.getStringExtra(EXTRA_HOST_PACKAGE)
    }

    /** El clipboard solo es legible con la ventana en foco: por eso no se empieza en onCreate. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) viewModel.start()
    }

    override fun onDestroy() {
        if (isFinishing) CryptoPanel.isOpen = false
        super.onDestroy()
    }

    private fun openMainApp() {
        packageManager.getLaunchIntentForPackage(packageName)
            ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        viewModel.close()
    }

    internal companion object {
        const val EXTRA_HOST_PACKAGE = "host_package"
    }
}
