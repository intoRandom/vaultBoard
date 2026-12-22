// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/CameraPermissionGate.kt

package com.vaultboard.feature.contacts.handshake.scan

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton

/**
 * Requests CAMERA permission before showing [content]. If denied, shows a retry prompt instead of
 * silently failing to load the camera (doc gap: previously no request was ever made at runtime).
 */
@Composable
fun CameraPermissionGate(onDenied: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
        )
    }
    var permanentlyDenied by remember { mutableStateOf(false) }

    val launcher =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    isGranted ->
                granted = isGranted
                if (!isGranted) permanentlyDenied = true
            }

    when {
        granted -> content()
        permanentlyDenied -> {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ErrorText("Camera permission is required to scan a QR code.")
                PrimaryButton("Grant permission", onClick = { launcher.launch(Manifest.permission.CAMERA) })
                SecondaryButton("Cancel", onClick = onDenied)
            }
        }
        else -> {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                launcher.launch(Manifest.permission.CAMERA)
            }
        }
    }
}
