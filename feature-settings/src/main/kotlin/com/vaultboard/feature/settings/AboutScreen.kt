// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/AboutScreen.kt

package com.vaultboard.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultboard.coreformat.VltbFile
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.SecondaryButton

private const val REPO_URL = "https://github.com/intoRandom/vaultBoard"
private const val SUPPORT_URL = "https://buymeacoffee.com/intorandom"

@Composable
internal fun AboutScreen(versionName: String) {
    val context = LocalContext.current
    var showLicenses by remember { mutableStateOf(false) }
    if (showLicenses) {
        LicensesScreen(onBack = { showLicenses = false })
        return
    }

    MenuScreen(
        title = stringResource(R.string.about_title),
        description = stringResource(R.string.about_description),
        blocks = listOf(
            { Text(stringResource(R.string.about_version, versionName)) },
            { HorizontalDivider() },
            {
                Section(
                    stringResource(R.string.about_files),
                    stringResource(R.string.about_files_description, VltbFile.MAX_CONTENT_LABEL)
                )
            },
            { HorizontalDivider() },
            { Section(stringResource(R.string.about_source), stringResource(R.string.about_source_description)) },
            { SecondaryButton(stringResource(R.string.about_source_action), onClick = { openInBrowser(context, REPO_URL) }) },
            { SecondaryButton(stringResource(R.string.about_licenses), onClick = { showLicenses = true }) },
            { HorizontalDivider() },
            { Section(stringResource(R.string.about_support), stringResource(R.string.about_support_description)) },
            { SecondaryButton(stringResource(R.string.about_support_action), onClick = { openInBrowser(context, SUPPORT_URL) }) }
        )
    )
}

@Composable
private fun Section(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        DescriptionText(description)
    }
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.about_no_browser, Toast.LENGTH_SHORT).show()
    }
}
