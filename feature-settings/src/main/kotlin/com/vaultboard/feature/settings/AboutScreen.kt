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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.SecondaryButton

// Placeholders — update these.
private const val REPO_URL = "https://github.com/yourorg/vaultBoard"
private const val SUPPORT_URL = "https://www.buymeacoffee.com/yourhandle"
@Composable
fun AboutScreen(versionName: String, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current

    MenuScreen(
            title = stringResource(R.string.about_title),
            onBack = onBack,
            blocks = listOf(
                    { Text(stringResource(R.string.about_description), textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth()) },
                    {
                        Text(
                                text = stringResource(R.string.about_source, REPO_URL),
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                        )
                    },
                    { HorizontalDivider() },
                    { Text(stringResource(R.string.about_support), fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                    {
                        Text(
                                stringResource(R.string.about_support_description),
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                        )
                    },
                    { SecondaryButton(stringResource(R.string.about_support_action), onClick = { openInBrowser(context, SUPPORT_URL) }) },
                    { HorizontalDivider() },
                    { Text(stringResource(R.string.about_version, versionName)) }
            )
    )
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.about_no_browser, Toast.LENGTH_SHORT).show()
    }
}
