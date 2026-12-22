// core-ui/src/main/kotlin/com/vaultboard/coreui/components/MenuScreen.kt

package com.vaultboard.coreui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultboard.corei18n.R

/**
 * Shared shell for every screen and sub-screen (doc: wizard steps, main menus, sub-menus). No
 * 50/50 split — fixed spacing between header and content, and between individual blocks. Scrolls
 * when content overflows; sizes itself to whatever the parent gives it (a future bottom nav bar
 * reduces available height from the parent, not from here). [description] explains what the screen is
 * for and what its actions do.
 */
@Composable
fun MenuScreen(
    title: String,
    description: String? = null,
    onBack: (() -> Unit)? = null,
    onDispose: (() -> Unit)? = null,
    blocks: List<@Composable () -> Unit>
) {
    if (onDispose != null) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose { onDispose() }
        }
    }

    if (onBack != null) {
        androidx.activity.compose.BackHandler(onBack = onBack)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (onBack != null) {
            Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Text(
                    title,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }

        Column(
                modifier =
                        Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (description != null) DescriptionText(description)
            blocks.forEach { block -> block() }
        }
    }
}
