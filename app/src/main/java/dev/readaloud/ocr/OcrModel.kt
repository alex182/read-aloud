package dev.readaloud.ocr

import android.graphics.Bitmap

/** An axis-aligned box in image pixels. Plain data so reading order is unit-testable. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerY get() = (top + bottom) / 2

    fun verticalOverlap(o: Box) = (minOf(bottom, o.bottom) - maxOf(top, o.top)).coerceAtLeast(0)
}

data class OcrLine(
    val text: String,
    val box: Box,
    /** 0..1, or null if the engine doesn't give one. */
    val confidence: Float? = null,
    /** How far the text drops per pixel to the right; 0 is level. */
    val slope: Float = 0f
)

data class OcrBlock(val lines: List<OcrLine>, val box: Box)

data class OcrResult(
    /** Blocks in reading order. */
    val blocks: List<OcrBlock>,
    /** Text to speak: paragraphs separated by blank lines. */
    val text: String,
    val millis: Long,
    val imageWidth: Int,
    val imageHeight: Int
) {
    val isEmpty get() = text.isBlank()
}

/** Text recognition on the phone. */
interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap): OcrResult
}
