// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrCameraPreview.kt
package com.vaultboard.feature.contacts.handshake.scan

import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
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
import com.google.mlkit.vision.common.InputImage
import com.vaultboard.corei18n.R
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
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
                                        Size(1280, 720),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                    )
                                )
                                .build()
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analysisExecutor) { imageProxy ->
                                handleFrame(
                                    imageProxy = imageProxy,
                                    alreadyEmitted = hasEmittedResult,
                                    scope = coroutineScope,
                                    onResult = { result ->
                                        hasEmittedResult = true
                                        onResult(result)
                                    }
                                )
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

/**
 * Decides whether a frame should be analyzed and delegates the actual
 * decode to QrCodeReader on the given [scope]. Single-frame decode failures
 * are not reported — the next frame simply retries.
 */
@OptIn(ExperimentalGetImage::class)
private fun handleFrame(
    imageProxy: ImageProxy,
    alreadyEmitted: Boolean,
    scope: CoroutineScope,
    onResult: (QrScanResult) -> Unit
) {
    if (alreadyEmitted) {
        imageProxy.close()
        return
    }

    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }

    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

    scope.launch {
        // Sin close() CameraX deja de entregar frames.
        try {
            val result = QrCodeReader.decodeFromImageProxyBytes(inputImage)
            val conclusive = result is QrScanResult.Success || (result is QrScanResult.Failure && result.conclusive)
            if (conclusive) onResult(result)
        } finally {
            imageProxy.close()
        }
    }
}
