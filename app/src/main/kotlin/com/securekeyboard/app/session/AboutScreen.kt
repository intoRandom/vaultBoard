// app/src/main/kotlin/com/securekeyboard/app/session/AboutScreen.kt

package com.securekeyboard.app.session

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.securekeyboard.app.BuildConfig
import com.securekeyboard.app.ui.components.MenuScreen

// Placeholders — update these.
private const val REPO_URL = "https://github.com/yourorg/secure-keyboard"
private const val SUPPORT_URL = "https://www.buymeacoffee.com/yourhandle"
private const val APP_DESCRIPTION =
        "Secure Keyboard is a privacy-focused Android keyboard that encrypts your messages before " +
                "they reach any messaging app. Your keys never leave your device."

@Composable
fun AboutScreen(onBack: (() -> Unit)? = null) {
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
                    { Button(onClick = { openInBrowser(context, SUPPORT_URL) }) { Text("Buy me a coffee") } },
                    { HorizontalDivider() },
                    { Text("Version ${BuildConfig.VERSION_NAME}") }
            )
    )
}

private fun openInBrowser(context: Context, url: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}