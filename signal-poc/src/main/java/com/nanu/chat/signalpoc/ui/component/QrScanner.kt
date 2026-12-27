package com.nanu.chat.signalpoc.ui.component

import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CameraX + ZXing QR scanner used by the "Link this device" flow. Calls
 * [onScanned] once with the raw decoded text (QR payload or manual-token QR).
 */
@Composable
fun QrScanner(
    modifier: Modifier = Modifier,
    onScanned: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val found = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val providerRef = remember { arrayOfNulls<ProcessCameraProvider>(1) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { providerRef[0]?.unbindAll() }
            executor.shutdown()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener(
                {
                    try {
                        val provider = future.get()
                        providerRef[0] = provider
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(executor) { image ->
                            decodeQr(image)?.let { text ->
                                if (found.compareAndSet(false, true)) {
                                    mainHandler.post { onScanned(text) }
                                }
                            }
                            image.close()
                        }
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    } catch (_: Throwable) {
                        // Camera unavailable or permission revoked; dialog still
                        // offers manual code entry.
                    }
                },
                ContextCompat.getMainExecutor(ctx)
            )
            previewView
        }
    )
}

private fun decodeQr(image: ImageProxy): String? = runCatching {
    if (image.planes.isEmpty()) return null
    val plane = image.planes[0]
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val buffer = plane.buffer
    val data = ByteArray(width * height)
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    if (pixelStride <= 0) return null
    val row = ByteArray(rowStride)
    for (r in 0 until height) {
        val offset = r * rowStride
        if (offset >= buffer.limit()) break
        buffer.position(offset)
        val remaining = buffer.remaining()
        val read = minOf(rowStride, remaining)
        if (read <= 0) break
        buffer.get(row, 0, read)
        for (c in 0 until width) {
            val index = c * pixelStride
            data[r * width + c] = if (index < read) row[index] else 0
        }
    }
    val source = PlanarYUVLuminanceSource(
        data, width, height, 0, 0, width, height, false
    )
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true
    )
    MultiFormatReader().decode(bitmap, hints).text
}.getOrNull()
