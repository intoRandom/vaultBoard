// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/ReceiveFileActivity.kt

package com.vaultboard.feature.vault

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.theme.VaultBoardTheme

/**
 * Entrada de archivos desde otras apps. Cualquiera puede abrirla, así que no muestra ni toca datos
 * privados: copia el archivo cifrado ([IncomingFile]) y abre la Main App, que pide desbloquear.
 */
class ReceiveFileActivity : ComponentActivity() {

    private var error by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VaultBoardTheme {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    MenuScreen(
                        title = stringResource(R.string.app_title),
                        onBack = ::finish,
                        blocks = listOf {
                            when (val message = error) {
                                null -> LoadingBlock(stringResource(R.string.vault_receiving))
                                else -> ErrorBlock(stringResource(message), stringResource(R.string.action_close), ::finish)
                            }
                        }
                    )
                }
            }
        }

        val uri = sharedUri()
        if (uri == null) {
            error = R.string.vault_error_unreadable
            return
        }
        lifecycleScope.launchCatching(onError = { error = R.string.vault_error_unreadable }) {
            val result = IncomingFile.receive(this@ReceiveFileActivity, uri)
            error = result.error
            if (result == IncomingFile.Result.READY) openMainApp()
        }
    }

    private fun sharedUri(): Uri? = when (intent.action) {
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> intent.data
    }

    private fun openMainApp() {
        packageManager.getLaunchIntentForPackage(packageName)
            ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}
