// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelActivity.kt

package com.vaultboard.feature.cryptopanel

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coreformat.VltbFile
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.files.SharedCopies
import com.vaultboard.coresession.keyboard.KeyboardGate
import com.vaultboard.coresession.lifecycle.SecureActivity
import com.vaultboard.coresession.lifecycle.openMainApp
import com.vaultboard.coresession.vault.LockReason
import com.vaultboard.coreui.theme.VaultBoardTheme
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Pantalla completa del panel cripto, independiente del teclado. Se cierra (y olvida todo) al pasar
 * a segundo plano; una rotación no la cierra (ver [SecureActivity]).
 */
class CryptoPanelActivity : SecureActivity() {

    private val viewModel: CryptoPanelViewModel by viewModels { CryptoPanelViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CryptoPanel.isOpen = true
        viewModel.hostPackage = intent.getStringExtra(EXTRA_HOST_PACKAGE)

        lifecycleScope.launch {
            viewModel.closed.first { it }
            finish()
        }
        lifecycleScope.launch {
            val file = viewModel.fileToShare.filterNotNull().first()
            // Si se cerró mientras se cifraba, no debe abrirse otra app por sorpresa.
            if (viewModel.closed.value) return@launch
            SharedCopies.send(
                this@CryptoPanelActivity, file, VltbFile.MIME_TYPE,
                chooserTitle = getString(R.string.panel_share_chooser), targetPackage = viewModel.hostPackage
            )
            viewModel.close()
        }
        setContent {
            VaultBoardTheme {
                KeyboardGate {
                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        CryptoPanelScreen(viewModel, onOpenMainApp = {
                            openMainApp()
                            viewModel.close()
                        })
                    }
                }
            }
        }
    }

    override fun onLock(reason: LockReason) = viewModel.lock(reason)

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

    internal companion object {
        const val EXTRA_HOST_PACKAGE = "host_package"
    }
}
