package dev.readaloud.ui.find

import org.junit.Assert.assertEquals
import org.junit.Test

class TypedTest {
    @Test
    fun saysLettersWordsAndDeletions() {
        assertEquals("g", typed("", "g"))
        assertEquals("gate", typed("gate", "gate "))
        assertEquals("12", typed("gate ", "gate 12"))
        assertEquals("Deleted e", typed("gate", "gat"))
        assertEquals("Empty", typed("gate", ""))
        assertEquals(null, typed("gate", "gate"))
    }
}
