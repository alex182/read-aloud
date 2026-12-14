package dev.readaloud.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * ML Kit Text Recognition v2, Latin script, with the model bundled in the APK: it runs on the
 * phone and never downloads anything (the app has no network permission anyway).
 */
class MlKitOcrEngine : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(bitmap: Bitmap): OcrResult {
        val t0 = SystemClock.elapsedRealtime()
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val blocks =
            text.textBlocks.mapNotNull { b ->
                val box = b.boundingBox?.toBox() ?: return@mapNotNull null
                OcrBlock(
                    lines = b.lines.mapNotNull { l ->
                        l.boundingBox?.let { OcrLine(l.text, it.toBox(), l.confidence()) }
                    },
                    box = box
                )
            }
        val paragraphs = ReadingOrder.order(ReadingOrder.clean(blocks))
        val ms = SystemClock.elapsedRealtime() - t0
        Log.i(TAG, "OCR ${bitmap.width}x${bitmap.height}: ${blocks.size} blocks in $ms ms")
        return OcrResult(
            blocks = paragraphs.map { lines -> OcrBlock(lines, lines.first().box) },
            text = ReadingOrder.toText(paragraphs),
            millis = ms,
            imageWidth = bitmap.width,
            imageHeight = bitmap.height
        )
    }

    private fun Text.Line.confidence(): Float? = runCatching { confidence }.getOrNull()?.takeIf { it > 0f }

    private fun Rect.toBox() = Box(left, top, right, bottom)

    companion object {
        const val TAG = "ReadAloud.OCR"
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
