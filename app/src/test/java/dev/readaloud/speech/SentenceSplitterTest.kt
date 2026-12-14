package dev.readaloud.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceSplitterTest {
    private fun split(s: String) = SentenceSplitter.split(s)

    @Test
    fun basicSentences() {
        assertEquals(listOf("Hello there.", "How are you?", "Fine!"), split("Hello there. How are you? Fine!"))
    }

    @Test
    fun singleNewlinesAreSpacesBlankLinesAreBreaks() {
        assertEquals(
            listOf("Take one tablet by mouth", "Do not drive"),
            split("Take one tablet\nby mouth\n\nDo not drive")
        )
    }

    @Test
    fun abbreviationsAndInitialsDoNotSplit() {
        assertEquals(
            listOf("Dr. Smith lives on Main St. near J. R. Park."),
            split("Dr. Smith lives on Main St. near J. R. Park.")
        )
        assertEquals(listOf("Use 2 tbsp. of oil, e.g. olive oil."), split("Use 2 tbsp. of oil, e.g. olive oil."))
    }

    @Test
    fun decimalsAndQuotes() {
        assertEquals(
            listOf("It costs 3.50 today.", "\"Really?\"", "Yes."),
            split("It costs 3.50 today. \"Really?\" Yes.")
        )
    }

    @Test
    fun numberedListSplits() {
        assertEquals(listOf("1.", "Mix the flour."), split("1. Mix the flour."))
    }

    @Test
    fun longSentenceIsChopped() {
        val long = (1..60).joinToString(", ") { "item $it" } + "."
        val parts = split(long)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 220 })
        assertEquals(long.replace(" ", ""), parts.joinToString("").replace(" ", ""))
    }

    @Test
    fun emptyAndWhitespace() {
        assertEquals(emptyList<String>(), split("  \n\n  "))
    }
}
