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
 * Full screen of the crypto panel, independent of the keyboard. It closes (and forgets everything) when
 * going to the background; a rotation does not close it (see [SecureActivity]).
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
            // If it was closed while encrypting, another app must not open by surprise.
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

    /** The clipboard can only be read with the window focused: that is why it does not start in onCreate. */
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
