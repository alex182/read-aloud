package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicineLabelTest {
    private var top = 0

    /** Lines under each other; a gap of [gap] pixels before this one. */
    private fun line(text: String, gap: Int = 10, confidence: Float? = 0.9f): OcrLine {
        top += gap
        return OcrLine(text, Box(100, top, 900, top + 40), confidence).also { top += 40 }
    }

    private fun read(vararg paragraphs: List<OcrLine>) =
        MedicineLabel.read(paragraphs.toList())?.map { p -> p.joinToString(" ") { it.text } }

    @Test
    fun importantPartsFirstAndNothingLost() {
        val label =
            arrayOf(
                listOf(line("RIVERSIDE PHARMACY"), line("Rx# 6054321")),
                listOf(line("TAKE 1 TABLET BY MOUTH"), line("TWICE DAILY")),
                listOf(line("LISINOPRIL 10 MG TABLET")),
                listOf(line("QTY 30"), line("NO REFILLS")),
                listOf(line("May cause dizziness."))
            )
        val said = read(*label)!!
        assertEquals(
            listOf(
                MedicineLabel.TITLE,
                "LISINOPRIL 10 MG TABLET",
                "TAKE 1 TABLET BY MOUTH TWICE DAILY",
                "NO REFILLS",
                "QTY 30",
                "RIVERSIDE PHARMACY Rx# 6054321",
                "May cause dizziness."
            ),
            said
        )
        val all = said.joinToString(" ")
        assertTrue(label.toList().flatten().all { it.text in all })
    }

    @Test
    fun nameAboveItsStrength() {
        val said = read(
            listOf(line("METOPROLOL SUCCINATE"), line("25 MG TABLETS")),
            listOf(line("Take one tablet daily")),
            listOf(line("Qty: 30 Refills: 1"))
        )
        assertEquals("METOPROLOL SUCCINATE 25 MG TABLETS", said!![1])
    }

    @Test
    fun amountsInDirectionsAreNotTheMedicine() {
        val said = read(
            listOf(line("Take 5 ml by mouth every 6 hours"), line("Do not take more than 20 ml in one day")),
            listOf(line("Qty: 120 ML Refills: 0")),
            listOf(line("Rx 1234567"))
        )
        assertEquals(MedicineLabel.NO_NAME, said!![1])
        assertEquals("Take 5 ml by mouth every 6 hours Do not take more than 20 ml in one day", said[2])
        assertEquals(MedicineLabel.CHECK, said[3])
    }

    @Test
    fun unclearAndMissingPartsAreSaid() {
        val unsure = read(
            listOf(line("WARFARIN 5 MG", confidence = 0.5f)),
            listOf(line("Take 1 tablet daily")),
            listOf(line("Refills: 1"))
        )
        assertEquals(MedicineLabel.UNCLEAR_NAME, unsure!![1])
        val letters = read(
            listOf(line("AMOXICILLIN 5OO MG")),
            listOf(line("Take 1 capsule daily")),
            listOf(line("Refills: 1"))
        )
        assertEquals(MedicineLabel.UNCLEAR_NAME, letters!![1])
        val none = read(listOf(line("WARFARIN 5 MG")), listOf(line("Rx 1234567")), listOf(line("Refills: 1")))
        assertTrue(MedicineLabel.NO_DIRECTIONS in none!!)
    }

    @Test
    fun otherTextIsLeftAlone() {
        assertNull(read(listOf(line("Take the bus to the clinic every day.")), listOf(line("Bring your card."))))
        assertNull(read(listOf(line("Milk 500 ml")), listOf(line("Qty 2")), listOf(line("Bread"))))
        assertNull(read(listOf(line("Free refills all day")), listOf(line("Take one cup"))))
    }

    @Test
    fun drugFactsDirectionsComeBeforeWarnings() {
        val panel =
            arrayOf(
                listOf(line("Drug Facts")),
                listOf(line("Active ingredient"), line("Ibuprofen 200 mg")),
                listOf(line("Uses relieves pain")),
                listOf(line("Warnings"), line("Do not use after surgery")),
                listOf(line("Drug Facts (continued)")),
                listOf(line("Stop use if pain gets worse")),
                listOf(line("Directions"), line("take 1 tablet every 4 hours")),
                listOf(line("Other information store in a dry place"))
            )
        assertEquals(
            listOf(
                "Drug Facts",
                "Active ingredient Ibuprofen 200 mg",
                "Uses relieves pain",
                "Directions take 1 tablet every 4 hours",
                "Warnings Do not use after surgery",
                "Stop use if pain gets worse",
                "Other information store in a dry place"
            ),
            read(*panel)
        )
        // A heading twice: the order can't be trusted.
        assertNull(read(*panel, listOf(line("Directions"))))
    }
}
