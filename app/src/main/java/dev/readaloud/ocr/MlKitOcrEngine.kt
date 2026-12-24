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
 * phone and never downloads anything.
 */
class MlKitOcrEngine(private val choices: () -> LabelChoices = { LabelChoices() }) : OcrEngine {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(bitmap: Bitmap): OcrResult {
        val t0 = SystemClock.elapsedRealtime()
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val blocks = text.toBlocks()
        val ms = SystemClock.elapsedRealtime() - t0
        Log.i(TAG, "ML Kit ${bitmap.width}x${bitmap.height}: ${blocks.size} blocks in $ms ms")
        return readingResult(blocks, bitmap, ms, choices())
    }

    companion object {
        const val TAG = "ReadAloud.OCR"
    }
}

/**
 * ML Kit's result as plain blocks. For a camera frame, [rotation] is what was given to ML Kit: it
 * turns the boxes upright, but leaves the corners as they were on the sensor.
 */
internal fun Text.toBlocks(rotation: Int = 0): List<OcrBlock> = textBlocks.mapNotNull { b ->
    val box = b.boundingBox?.toBox() ?: return@mapNotNull null
    OcrBlock(
        lines = b.lines.mapNotNull { l ->
            l.boundingBox?.let { OcrLine(l.text, it.toBox(), l.confidence(), l.slope(rotation)) }
        },
        box = box
    )
}

private fun Text.Line.confidence(): Float? = runCatching { confidence }.getOrNull()?.takeIf { it > 0f }

/** From the corners (clockwise from the top left): the average of the top and bottom edges. */
private fun Text.Line.slope(rotation: Int): Float {
    val c = cornerPoints?.takeIf { it.size == 4 } ?: return 0f
    val x = (c[1].x - c[0].x) + (c[2].x - c[3].x)
    val y = (c[1].y - c[0].y) + (c[2].y - c[3].y)
    val (dx, dy) =
        when (rotation) {
            90 -> -y to x
            180 -> -x to -y
            270 -> y to -x
            else -> x to y
        }
    return if (dx <= 0) 0f else (dy.toFloat() / dx).coerceIn(-1f, 1f)
}

private fun Rect.toBox() = Box(left, top, right, bottom)

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
