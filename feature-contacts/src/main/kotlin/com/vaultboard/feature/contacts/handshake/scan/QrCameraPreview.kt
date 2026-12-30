// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrCameraPreview.kt
package com.vaultboard.feature.contacts.handshake.scan

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vaultboard.corei18n.R
import java.util.concurrent.Executors
import kotlinx.coroutines.launch

/**
 * Live camera QR scanner. Emits a single successful scan via [onResult] and
 * stops further analysis afterward. Terminal camera errors (bind failure)
 * are also reported via [onResult] as a Failure.
 *
 * Shares QrCodeReader with the gallery-image path, so live-camera and
 * uploaded-image scans go through the same decode logic.
 */
@Composable
fun QrCameraPreview(
    onResult: (QrScanResult) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val coroutineScope = rememberCoroutineScope()
    var hasEmittedResult by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        // A post-quantum code has 117 modules per side.
                                        Size(1920, 1080),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .build()
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analysisExecutor) { imageProxy ->
                                handleFrame(imageProxy, alreadyEmitted = hasEmittedResult) { result ->
                                    // On the main thread, and only if the screen is still open.
                                    coroutineScope.launch {
                                        if (!hasEmittedResult) {
                                            hasEmittedResult = true
                                            onResult(result)
                                        }
                                    }
                                }
                            }
                        }

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    } catch (e: Exception) {
                        onResult(QrScanResult.Failure(R.string.qr_error_camera))
                    }
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** A frame in which nothing can be read is not reported: the next one tries again. */
private fun handleFrame(frame: ImageProxy, alreadyEmitted: Boolean, onResult: (QrScanResult) -> Unit) {
    // Without close(), CameraX stops delivering frames.
    frame.use {
        if (alreadyEmitted) return
        val result = QrCodeReader.decodeFrame(it)
        if (result is QrScanResult.Success || (result is QrScanResult.Failure && result.conclusive)) onResult(result)
    }
}
