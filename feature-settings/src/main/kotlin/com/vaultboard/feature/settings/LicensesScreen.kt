// feature-settings/src/main/kotlin/com/vaultboard/feature/settings/LicensesScreen.kt

package com.vaultboard.feature.settings

import android.content.Context
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The legal notices, copied from the repository at build time (`copyLicenses`). */
@Composable
internal fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val licenses by produceState<List<String>?>(initialValue = null) { value = readLicenses(context) }
    val loaded = licenses
    MenuScreen(
        title = stringResource(R.string.about_licenses),
        onBack = onBack,
        blocks = if (loaded == null) listOf({ LoadingBlock(stringResource(R.string.loading)) })
        else loaded.map { text ->
            {
                Text(text, fontSize = 12.sp, lineHeight = 16.sp)
                HorizontalDivider()
            }
        }
    )
}

private suspend fun readLicenses(context: Context): List<String> = withContext(Dispatchers.IO) {
    val files = context.assets.list("licenses").orEmpty().sorted()
    files.map { name -> context.assets.open("licenses/$name").bufferedReader().use { it.readText().trim('\n') } }
}
