package dev.readaloud.camera

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.readaloud.ocr.OcrBlock
import dev.readaloud.ocr.await
import dev.readaloud.ocr.toBlocks

/**
 * Reads preview frames with ML Kit, at most every [intervalMillis], and reports the upright
 * frame size, the text and (with [barcodes] on) the product barcodes found, on the main thread. Frames are dropped while one is being
 * processed (STRATEGY_KEEP_ONLY_LATEST on the use case).
 */
class TextFrameAnalyzer(
    private val intervalMillis: Long = 350,
    private val onText: (width: Int, height: Int, blocks: List<OcrBlock>, codes: List<String>) -> Unit
) : ImageAnalysis.Analyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val barcodeFinder = lazy { BarcodeFinder() }
    private var last = 0L

    @Volatile
    var enabled = true

    @Volatile
    var barcodes = false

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
        val image = InputImage.fromMediaImage(media, rotation)
        val text = recognizer.process(image)
        val codes = if (barcodes) barcodeFinder.value.process(image) else Tasks.forResult(emptyList())
        // The frame can only be let go once both are done with it.
        Tasks.whenAllComplete(text, codes).addOnCompleteListener {
            proxy.close()
            if (enabled && text.isSuccessful) {
                val found = if (codes.isSuccessful) BarcodeFinder.codes(codes.result) else emptyList()
                onText(w, h, text.result.toBlocks(rotation), found)
            }
        }
    }

    /** The text of a still, upright picture. */
    suspend fun read(picture: Bitmap): List<OcrBlock> =
        recognizer.process(InputImage.fromBitmap(picture, 0)).await().toBlocks()

    fun close() {
        recognizer.close()
        if (barcodeFinder.isInitialized()) barcodeFinder.value.close()
    }
}
