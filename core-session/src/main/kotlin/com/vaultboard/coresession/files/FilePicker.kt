// core-session/src/main/kotlin/com/vaultboard/coresession/files/FilePicker.kt

package com.vaultboard.coresession.files

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.lifecycle.LockException
import com.vaultboard.coresession.lifecycle.SecureActivity
import com.vaultboard.coresession.sessionComponents
import com.vaultboard.coresession.ui.durationText
import com.vaultboard.coresession.vault.LockTime
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.SecondaryButton

/**
 * The only place that opens files and images from the phone. Always uses Android's picker: since it knows
 * which app that is, vaultBoard locks if the user types in any other. The time is [LockTime.PICKER].
 *
 * [onPicked] is not called if it was cancelled or if vaultBoard was locked in the meantime.
 */
@Composable
fun PickFileButton(label: String, mimeType: String, onOpen: () -> Unit = {}, onPicked: (Uri) -> Unit) {
    val context = LocalContext.current
    val times by context.sessionComponents.lockTimes.current.collectAsState()
    var failed by remember { mutableStateOf(false) }
    val currentOnPicked by rememberUpdatedState(onPicked)
    val pickerPackage = remember { systemPickerPackage(context) }
    val activity = LocalActivity.current as? SecureActivity

    fun open() {
        failed = false
        if (activity == null || pickerPackage == null) {
            failed = true
            return
        }
        val ticket = LockException.begin(context, LockException.Reason.PICKER, pickerPackage)
        try {
            activity.openPicker(openDocument(mimeType).setPackage(pickerPackage)) { uri ->
                if (LockException.finish(ticket) && uri != null) currentOnPicked(uri)
            }
        } catch (e: Exception) {
            LockException.finish(ticket)
            failed = true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryButton(label, onClick = {
            onOpen()
            open()
        })
        if (failed) ErrorText(stringResource(R.string.picker_unavailable))
        else DescriptionText(
            stringResource(
                R.string.picker_time_limit, LocalResources.current.durationText(times.getValue(LockTime.PICKER))
            )
        )
    }
}

private fun openDocument(mimeType: String): Intent =
    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mimeType)

private fun systemPickerPackage(context: Context): String? = context.packageManager.resolveActivity(
    openDocument("*/*"), PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
)?.activityInfo?.packageName
