// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/AboutScreen.kt

package com.vaultboard.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.SecondaryButton

// Placeholders — update these.
private const val REPO_URL = "https://github.com/yourorg/vaultBoard"
private const val SUPPORT_URL = "https://www.buymeacoffee.com/yourhandle"
private const val APP_DESCRIPTION =
        "vaultBoard is a privacy-focused Android keyboard that encrypts your messages before " +
                "they reach any messaging app. Your keys never leave your device."

@Composable
fun AboutScreen(versionName: String, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current

    MenuScreen(
            title = "About",
            onBack = onBack,
            blocks = listOf(
                    { Text(APP_DESCRIPTION, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth()) },
                    {
                        Text(
                                text = "Source code: $REPO_URL",
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                        )
                    },
                    { HorizontalDivider() },
                    { Text("Support", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                    {
                        Text(
                                "If you find this app useful, consider supporting its development.",
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                        )
                    },
                    { SecondaryButton("Buy me a coffee", onClick = { openInBrowser(context, SUPPORT_URL) }) },
                    { HorizontalDivider() },
                    { Text("Version $versionName") }
            )
    )
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
    }
}
