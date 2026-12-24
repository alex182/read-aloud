package dev.readaloud.ui.magnifier

import dev.readaloud.ocr.Box
import dev.readaloud.ui.voice.MagnifierColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MagnificationTest {
    @Test
    fun zoomStepsUpThenStartsOver() {
        assertEquals(
            listOf(3f, 5f, 8f, 1f, 2f),
            generateSequence(2f) {
                Magnification.next(it)
            }.drop(1).take(5).toList()
        )
        assertEquals(5f, Magnification.next(3.4f))
        // A held picture can't show more than was in view when it was taken.
        assertEquals(3f, Magnification.next(8f, from = 3f))
        assertEquals(9f, Magnification.next(10f, from = 9f))
        assertEquals(listOf("2", "3.4"), listOf(Magnification.name(2f), Magnification.name(3.4f)))
    }

    private fun apply(m: FloatArray, gray: Float) = (0..2).map { r ->
        (m[r * 5] * gray + m[r * 5 + 1] * gray + m[r * 5 + 2] * gray + m[r * 5 + 4]).coerceIn(0f, 255f)
    }

    @Test
    fun darkPrintOnPaperGetsTheNamedColors() {
        assertNull(Magnification.matrix(MagnifierColors.NATURAL))
        val print = 50f
        val paper = 210f
        val yellow = Magnification.matrix(MagnifierColors.YELLOW_ON_BLACK)!!
        assertEquals(listOf(0f, 0f, 0f), apply(yellow, paper))
        assertTrue(apply(yellow, print).let { (r, g, b) -> r > 254 && g > 254 && b == 0f })
        val white = Magnification.matrix(MagnifierColors.BLACK_ON_WHITE)!!
        assertEquals(listOf(0f, 0f, 0f), apply(white, print))
        assertTrue(apply(white, paper).all { it > 254 })
    }

    @Test
    fun knowsWhichPartIsOnScreen() {
        // Fills a square: the sides are cut off a wide picture.
        assertEquals(Box(100, 0, 300, 200), Magnification.visible(400, 200, 1000, 1000, 1f))
        assertEquals(Box(150, 50, 250, 150), Magnification.visible(400, 200, 1000, 1000, 2f))
        assertEquals(10f, Magnification.scale(400, 200, 1000, 1000, 2f), 0.001f)
    }
}
