package dev.readaloud.ocr

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpiryDateTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun line(text: String, top: Int = 0, left: Int = 0, confidence: Float = 0.9f) =
        OcrLine(text, Box(left, top, left + 400, top + 40), confidence)

    private fun said(vararg lines: String) =
        ExpiryDate.find(lines.mapIndexed { i, t -> line(t, i * 60) }, today)?.spoken(today)

    @Test
    fun manyWaysToPrintADate() {
        val march = "Best by March 3, 2027. That is in 2 months."
        for (t in listOf(
            "BEST BY MAR 03 2027",
            "Best if used by 03 MAR 27",
            "Best before 03MAR2027",
            "BEST BY MAR0327",
            "BB March 3, 2027",
            "BEST BY 2027-03-03",
            "BEST BY O3 MAR 2O27 14:22",
            "best by 2027 MAR 03"
        )) {
            assertEquals(t, march, said(t))
        }
        assertEquals("Best by March 2027. That is in 3 months.", said("BEST BY MAR 2027"))
        assertEquals("Use by August 2027. That is in 8 months.", said("EXP 08/2027"))
        assertEquals("Sell by December 25, 2026. That is in 2 days.", said("Sell by 25/12/26"))
    }

    @Test
    fun saysHowLongAgo() {
        assertEquals("Use by December 20, 2026. Expired 3 days ago.", said("USE BY DEC 20 2026"))
        assertEquals("Best by December 20, 2026. That was 3 days ago.", said("BEST BY DEC 20 2026"))
        assertEquals("Use by December 23, 2026. That is today.", said("EXP DEC 23 2026"))
        assertEquals("Use by December 2026. That is in 8 days.", said("EXP DEC 2026"))
        assertEquals("Use by December 2024. Expired 23 months ago.", said("EXP 12/2024"))
    }

    @Test
    fun uncertainDatesAreSaidToBe() {
        assertEquals("Best by 03/04/27, probably March 4, 2027. That is in 2 months.", said("BEST BY 03/04/27"))
        assertEquals("Use by 08/27, probably August 2027. That is in 8 months.", said("EXP 08/27"))
        assertEquals("Best by MAR 27. I am not sure what date that is.", said("BEST BY MAR 27"))
        assertEquals("Best by 08/27. I am not sure what date that is.", said("BEST BY 08/27"))
    }

    @Test
    fun dateApartFromItsWords() {
        assertEquals("Best by March 3, 2030. That is in 3 years.", said("TOMATO SOUP", "BEST BY", "03 MAR 2030 L2417"))
        val beside = listOf(line("BEST BY"), line("MAR 03 2030", left = 440))
        assertEquals(LocalDate.of(2030, 3, 3), ExpiryDate.find(beside, today)?.date)
    }

    @Test
    fun otherDatesAreNotExpiryDates() {
        for (t in listOf(
            "Tuesday, March 3, 2027",
            "MFG MAR 03 2027",
            "Best by the sea",
            "BEST BY 45 MAR 2027",
            "BEST BY MAR 03 2077"
        )) {
            assertNull(t, said(t)?.takeIf { "not sure" !in it })
        }
        assertNull(said("See lid for best by date", "", "", "", "MAR 03 2027"))
        assertNull(said("BEST BY", "MFG MAR 03 2027"))
        assertNull(ExpiryDate.find(listOf(line("BEST BY MAR 03 2027", confidence = 0.4f)), today))
    }
}
