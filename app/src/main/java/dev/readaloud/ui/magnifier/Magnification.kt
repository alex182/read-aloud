package dev.readaloud.ui.magnifier

import dev.readaloud.ocr.Box
import dev.readaloud.ui.voice.MagnifierColors
import kotlin.math.roundToInt

/** Zoom steps and color changes for the magnifier. Plain Kotlin. */
object Magnification {
    val levels = listOf(1f, 2f, 3f, 5f, 8f)
    const val MAX = 10f

    /** The next step up from [zoom], or back to the smallest one that is at least [from]. */
    fun next(zoom: Float, from: Float = levels.first()): Float =
        levels.firstOrNull { it > zoom + 0.05f } ?: levels.firstOrNull { it >= from } ?: from

    /** "2", "3.4". */
    fun name(zoom: Float): String {
        val tenths = Math.round(zoom * 10)
        return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    }

    /** Screen pixels per picture pixel, for a picture that fills the screen area and is then enlarged by [more]. */
    fun scale(width: Int, height: Int, areaWidth: Int, areaHeight: Int, more: Float): Float =
        maxOf(areaWidth.toFloat() / width, areaHeight.toFloat() / height) * more

    /** The part of a [width] by [height] picture that is on screen then. */
    fun visible(width: Int, height: Int, areaWidth: Int, areaHeight: Int, more: Float): Box {
        if (areaWidth <= 0 || areaHeight <= 0) return Box(0, 0, width, height)
        val scale = scale(width, height, areaWidth, areaHeight, more)
        val x = areaWidth / scale / 2
        val y = areaHeight / scale / 2
        return Box(
            (width / 2f - x).roundToInt(),
            (height / 2f - y).roundToInt(),
            (width / 2f + x).roundToInt(),
            (height / 2f + y).roundToInt()
        )
    }

    /**
     * A 4x5 color matrix, or null for the camera's own colors. The others turn the picture into
     * shades of one color with twice the contrast.
     */
    fun matrix(colors: MagnifierColors): FloatArray? = when (colors) {
        MagnifierColors.NATURAL -> null
        MagnifierColors.BLACK_ON_WHITE -> shades(CONTRAST, blue = true)
        MagnifierColors.WHITE_ON_BLACK -> shades(-CONTRAST, blue = true)
        MagnifierColors.YELLOW_ON_BLACK -> shades(-CONTRAST, blue = false)
    }

    private fun shades(k: Float, blue: Boolean): FloatArray {
        val row = floatArrayOf(0.299f * k, 0.587f * k, 0.114f * k, 0f, MIDDLE * (1 - k))
        val none = FloatArray(5)
        return row + row + (if (blue) row else none) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    }

    private const val CONTRAST = 2f
    private const val MIDDLE = 128f
}
