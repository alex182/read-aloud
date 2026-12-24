package dev.readaloud.camera

import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import android.util.Size
import android.view.View
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Where the reader gets a picture from: the camera, or a test image (T12). */
fun interface ImageSource {
    /** An upright bitmap of what to read. */
    suspend fun capture(): Bitmap
}

/** The bound back camera. Created by [CameraPreview]. */
class CameraHandle internal constructor() : ImageSource {
    internal var capture: ImageCapture? = null
    internal var camera: Camera? = null

    /** How far the camera itself can zoom in; 1 is no zoom. */
    val maxZoom: Float get() = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f

    fun zoom(ratio: Float) {
        val c = camera ?: return
        val now = c.cameraInfo.zoomState.value ?: return
        val wanted = ratio.coerceIn(now.minZoomRatio, now.maxZoomRatio)
        if (wanted != now.zoomRatio) c.cameraControl.setZoomRatio(wanted)
    }

    val hasTorch: Boolean get() = camera?.cameraInfo?.hasFlashUnit() == true

    fun torch(on: Boolean) {
        camera?.cameraControl?.enableTorch(on)
    }

    override suspend fun capture(): Bitmap {
        val ic = capture ?: error("Camera is not ready")
        val image =
            suspendCancellableCoroutine { cont ->
                ic.takePicture(
                    Runnable::run,
                    object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)

                        override fun onError(e: ImageCaptureException) = cont.resumeWithException(e)
                    }
                )
            }
        return image.use { it.toUprightBitmap() }
    }
}

private fun ImageProxy.toUprightBitmap(): Bitmap {
    val bmp = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return bmp
    val m = Matrix().apply { postRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
}

/**
 * Full-size back-camera preview. Binds Preview + ImageCapture to the screen's lifecycle and
 * hands back a [CameraHandle] for capture and the light.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    analyzer: ImageAnalysis.Analyzer? = null,
    /** Aiming help (T9): small frames are enough to find text and are fast to scan. */
    analysisSize: Size = Size(1280, 720),
    /** Allows [colors], and scaling with a modifier. Uses a little more power. */
    filtered: Boolean = false,
    /** A 4x5 color matrix for the picture on screen; null leaves it as it is. */
    colors: FloatArray? = null,
    onReady: (CameraHandle) -> Unit,
    onError: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val handle = remember { CameraHandle() }
    val previewView =
        remember {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                if (filtered) implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                // The preview is decoration for people with some sight; the screen speaks for itself.
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get().also { provider = it }
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val capture =
                    ImageCapture
                        .Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                val analysis =
                    analyzer?.let { a ->
                        ImageAnalysis
                            .Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setResolutionSelector(
                                ResolutionSelector
                                    .Builder()
                                    .setResolutionStrategy(
                                        ResolutionStrategy(
                                            analysisSize,
                                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                                        )
                                    ).build()
                            ).build()
                            .also { it.setAnalyzer(Executors.newSingleThreadExecutor(), a) }
                    }
                p.unbindAll()
                val useCases = listOfNotNull(preview, capture, analysis).toTypedArray()
                handle.camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, *useCases)
                handle.capture = capture
                onReady(handle)
            } catch (t: Throwable) {
                Log.e("ReadAloud.Camera", "bind failed", t)
                onError(t)
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            handle.torch(false)
            provider?.unbindAll()
            handle.capture = null
            handle.camera = null
        }
    }
    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize(),
        update = { v ->
            if (filtered) {
                val paint = colors?.let { Paint().apply { colorFilter = ColorMatrixColorFilter(it) } }
                v.setLayerType(if (paint == null) View.LAYER_TYPE_NONE else View.LAYER_TYPE_HARDWARE, paint)
            }
        }
    )
}
