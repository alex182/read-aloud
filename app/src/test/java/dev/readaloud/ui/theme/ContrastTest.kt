package dev.readaloud.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test
    fun knownRatios() {
        assertEquals(21.0, contrastRatio(0xFFFFFF, 0x000000), 0.01)
        assertEquals(1.0, contrastRatio(0x777777, 0x777777), 0.001)
    }

    @Test
    fun everyTextPairIsAtLeast7to1() {
        val failures =
            Palette.textPairs
                .map { (name, fg, bg) -> name to contrastRatio(fg, bg) }
                .filter { it.second < 7.0 }
        assertTrue("Below 7:1: $failures", failures.isEmpty())
    }
}
