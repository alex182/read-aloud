package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordFinderTest {
    private var now = 10_000L
    private val finder = WordFinder("gate 12", now)

    private fun line(text: String, left: Int, top: Int, width: Int = 300, height: Int = 60) =
        OcrLine(text, Box(left, top, left + width, top + height), 0.9f)

    private fun frame(vararg lines: OcrLine): String? {
        now += 350
        return finder.onFrame(1080, 1440, lines.map { OcrBlock(listOf(it), it.box) }, now)
    }

    @Test
    fun saysWhereTheWordIs() {
        assertNull(frame(line("Gate 12", 0, 100)))
        assertNull(finder.level(now))
        assertEquals("Found. Gate 12. Up and to the left.", frame(line("Gate 12", 0, 100)))
        val far = finder.level(now)!!
        assertNull(frame(line("Gate 12", 390, 700))) // moved, but it has only just spoken
        assertTrue(finder.level(now)!! > far)
        val said = (1..10).mapNotNull { frame(line("Gate 12", 390, 700)) }
        assertEquals(listOf("Straight ahead."), said)
        assertEquals("Gate 12. Straight ahead.", finder.status(now))
    }

    @Test
    fun saysWhenItIsLostAndThatItIsStillLooking() {
        repeat(2) { frame(line("Gate 12", 0, 700)) }
        val said = (1..60).mapNotNull { frame(line("Gate 14", 300, 700)) }
        assertEquals("Lost it. It was to the left.", said.first())
        assertEquals("Still looking for gate 12.", said[1])
        assertEquals("Looking for gate 12.", finder.status(now))
    }

    @Test
    fun directionsAreForThePartOnScreen() {
        val block = line("Gate 12", 390, 700).let { OcrBlock(listOf(it), it.box) }
        // Right of the middle of a zoomed-in view, though in the middle of the frame.
        val view = Box(100, 500, 600, 1000)
        val said = (1..2).mapNotNull { finder.onFrame(1080, 1440, listOf(block), now + it * 350, view) }
        assertEquals(listOf("Found. Gate 12. To the right."), said)
        assertEquals(block.box, finder.box(now + 700))
    }

    private fun find(wanted: String, vararg text: String) =
        WordFinder.find(wanted, text.mapIndexed { i, t -> line(t, 0, i * 300) })?.first

    @Test
    fun numbersMustBeExactAndLongWordsNearly() {
        assertNull(find("gate 12", "Gate 13", "Gate 1", "Gate 112"))
        assertEquals("Gates 10-20 Gate 12", find("GATE 12", "Gates 10-20 Gate 12"))
        assertEquals("Not with alcohol", find("alcohol", "Not with alcohol."))
        assertNotNull(find("B10", "Room B1O"))
        assertNotNull(find("gate 12", "GATE12"))
        assertNotNull(find("restrooms", "Restroorns"))
        assertNull(find("exit", "Exist", "Taxi"))
        assertNull(find("...", "Gate"))
    }

    @Test
    fun wordsApartButTogether() {
        val sign = listOf(line("GATE", 400, 300, 200, 50), line("12", 420, 380, 160, 200))
        assertEquals("GATE 12", WordFinder.find("gate 12", sign)?.first)
        val far = listOf(line("GATE", 0, 0, 200, 50), line("12", 800, 1200, 100, 50))
        assertNull(WordFinder.find("gate 12", far))
    }
}
