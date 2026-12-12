// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/handshake/scan/QrImagePicker.kt
package com.securekeyboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/**
 * Launches the system image picker (e.g. to select a QR screenshot forwarded
 * from a chat) and decodes it through the same QrCodeReader path used by
 * live camera scanning.
 *
 * Returns a launcher function to invoke (e.g. from a button's onClick).
 */
@Composable
fun rememberQrImagePickerLauncher(
    onResult: (QrScanResult) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        scope.launch {
            val bitmap = decodeBitmapFromUri(uri, context)
            if (bitmap == null) {
                onResult(QrScanResult.Failure("No se pudo leer la imagen"))
                return@launch
            }
            onResult(QrCodeReader.decodeFromBitmap(bitmap))
        }
    }

    return remember {
        { launcher.launch("image/*") }
    }
}

private fun decodeBitmapFromUri(uri: Uri, context: android.content.Context): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source)
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    } catch (e: Exception) {
        null
    }
}