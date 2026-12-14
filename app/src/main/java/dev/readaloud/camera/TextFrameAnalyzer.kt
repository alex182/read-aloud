package dev.readaloud.camera

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.readaloud.ocr.Box

/**
 * Runs fast text detection on preview frames, at most every [intervalMillis], and reports the
 * upright frame size and line boxes on the main thread. Frames are dropped while one is being
 * processed (STRATEGY_KEEP_ONLY_LATEST on the use case).
 */
class TextFrameAnalyzer(
    private val intervalMillis: Long = 350,
    private val onLines: (width: Int, height: Int, lines: List<Box>) -> Unit
) : ImageAnalysis.Analyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var last = 0L

    @Volatile
    var enabled = true

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val media = proxy.image
        if (!enabled || media == null || now - last < intervalMillis) {
            proxy.close()
            return
        }
        last = now
        val rotation = proxy.imageInfo.rotationDegrees
        val (w, h) = if (rotation % 180 == 0) proxy.width to proxy.height else proxy.height to proxy.width
        recognizer
            .process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { text ->
                val lines =
                    text.textBlocks.flatMap { b ->
                        b.lines.mapNotNull { l ->
                            l.boundingBox?.takeIf { l.text.any(Char::isLetterOrDigit) }?.let {
                                Box(it.left, it.top, it.right, it.bottom)
                            }
                        }
                    }
                if (enabled) onLines(w, h, lines)
            }.addOnCompleteListener { proxy.close() }
    }

    fun close() = recognizer.close()
}
