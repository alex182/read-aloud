package dev.readaloud.ocr

import android.graphics.Bitmap
import dev.readaloud.ui.voice.OcrModel
import java.time.LocalDate
import kotlinx.coroutines.flow.StateFlow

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

    /** Loads the model ahead of the first picture, if that takes a while. */
    suspend fun prepare() = Unit
}

/** An engine with more than one model, which the reading screens can swap. */
interface SwappableOcr : OcrEngine {
    val model: StateFlow<OcrModel>

    /** Uses [model] from the next picture on, until [useDefault]. */
    fun use(model: OcrModel)

    /** Back to the model chosen in Settings. */
    fun useDefault()
}

/** What the user wants to hear first on labels. */
data class LabelChoices(
    /** Names of nutrients. */
    val nutrients: List<String> = emptyList(),
    /** Medicine labels: the important parts first, or as printed. */
    val medicineFirst: Boolean = true,
    /** Today, to say an expiry date on a package first and how far off it is; null for not. */
    val today: LocalDate? = null
)

/** Puts recognized blocks in the order to read them: as a nutrition or medicine label, or as ordinary text. */
internal fun readingResult(blocks: List<OcrBlock>, bitmap: Bitmap, millis: Long, choices: LabelChoices): OcrResult {
    val clean = ReadingOrder.clean(blocks)
    val lines = clean.flatMap { it.lines }
    val label =
        NutritionLabel.read(clean, choices.nutrients)
            ?: if (choices.medicineFirst) MedicineLabel.read(ReadingOrder.order(clean), lines) else null
    val paragraphs = label ?: ReadingOrder.order(clean)
    // Not on medicine and nutrition labels, which have their own order.
    val expiry = choices.today?.takeIf { label == null }?.let { ExpiryDate.find(lines, it)?.spoken(it) }
    return OcrResult(
        blocks = paragraphs.map { lines -> OcrBlock(lines, lines.first().box) },
        text = listOfNotNull(expiry, ReadingOrder.toText(paragraphs)).joinToString("\n\n"),
        millis = millis,
        imageWidth = bitmap.width,
        imageHeight = bitmap.height
    )
}
