package dev.readaloud.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTextTest {
    private fun check(printed: String, spoken: String) = assertEquals(spoken, SpokenText.of(printed))

    @Test
    fun units() {
        check("Total Fat 8g, 10%", "Total Fat 8 grams, 10%")
        check("Vitamin D 2mcg", "Vitamin D 2 micrograms")
        check("Iron 1mg", "Iron 1 milligram")
        check("AMOXICILLIN 500 MG", "AMOXICILLIN 500 milligrams")
        check("Dietary Fiber <1g", "Dietary Fiber less than 1 gram")
        check("Trans Fat 0.5g", "Trans Fat 0.5 grams")
    }

    @Test
    fun fractionsBeforeMeasures() {
        check("Serving size 2/3 cup (55g)", "Serving size two thirds cup (55 grams)")
        check("1 1/2 cups", "1 and one half cups")
    }

    @Test
    fun otherTextIsLeftAlone() {
        for (s in listOf("5G network", "Due 1/2", "Gate 12 G", "3/4/2026", "Room 4b")) check(s, s)
    }
}
