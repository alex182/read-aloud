package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveReaderTest {
    private val said = mutableListOf<String>()
    private val voice =
        object : LiveReader.Voice {
            override var busy = false
            override var mine = false

            override fun say(text: String) {
                said += text.replace('\n', ' ')
                busy = true
                mine = true
            }

            fun finish() {
                busy = false
                mine = false
            }
        }
    private val reader = LiveReader(voice)
    private var now = 10_000L

    private fun line(text: String, top: Int = 800, left: Int = 200, right: Int = 900, confidence: Float = 0.9f) =
        OcrLine(text, Box(left, top, right, top + 50), confidence)

    /** One frame with each line as its own block, 350 ms after the last. */
    private fun frame(vararg lines: OcrLine, times: Int = 1) = repeat(times) {
        now += 350
        reader.onFrame(1080, 1920, lines.map { OcrBlock(listOf(it), it.box) }, now)
    }

    private fun block(lines: List<OcrLine>) = OcrBlock(
        lines,
        Box(
            lines.minOf { it.box.left },
            lines.first().box.top,
            lines.maxOf { it.box.right },
            lines.last().box.bottom
        )
    )

    @Test
    fun readsOnceWhenTwoFramesAgree() {
        frame(line("Waiting room"))
        assertEquals(emptyList<String>(), said)
        frame(line("Waiting room"))
        assertEquals(listOf("Waiting room"), said)
        voice.finish()
        frame(line("Waiting room"), times = 60) // 21 s on the same sign
        assertEquals(1, said.size)
    }

    @Test
    fun smallMisreadingsDoNotRepeatALine() {
        frame(line("Please take a number"), times = 2)
        voice.finish()
        repeat(4) {
            frame(line("P1ease take a nunber"))
            frame(line("Please take a nurnber", top = 810))
        }
        frame(line("Please toke a number", top = 500), times = 4) // moved, and misread
        assertEquals(listOf("Please take a number"), said)
    }

    @Test
    fun otherNumbersAndLettersAreNewText() {
        val texts =
            listOf("Platform 2", "Platform 3", "Platform A", "Platform B", "Dose 10mg", "Dose 100mg", "Dose 15mg")
        for (t in texts) {
            frame(line(t), times = 2)
            voice.finish()
        }
        assertEquals(texts, said)
    }

    @Test
    fun aMissingWordElsewhereIsNewText() {
        frame(line("Do take with alcohol"), times = 2)
        voice.finish()
        frame(line("Do not take with alcohol", top = 300), times = 2)
        assertEquals("Do not take with alcohol", said.last())
    }

    @Test
    fun readsAgainAfterLongEnoughAway() {
        frame(line("Exit"), times = 2)
        voice.finish()
        frame(times = 10)
        frame(line("Exit"), times = 2)
        assertEquals(1, said.size)
        frame(times = 25)
        frame(line("Exit"), times = 2)
        assertEquals(listOf("Exit", "Exit"), said)
    }

    @Test
    fun somethingNewInterruptsOnlyOnceTheOldTextIsGone() {
        val a = line("Fire door keep shut")
        val b = line("Staff only", top = 300)
        frame(a, times = 2)
        frame(a, b, times = 6)
        assertEquals(1, said.size) // still looking at the first
        frame(b, times = 5)
        assertEquals(listOf("Fire door keep shut", "Staff only"), said)
        voice.finish()
        frame(a, b, times = 2)
        assertEquals("Fire door keep shut", said.last()) // it was cut off, so it isn't lost
    }

    @Test
    fun finishesWhenThereIsNothingNew() {
        frame(line("Fire door keep shut"), times = 2)
        frame(times = 20)
        assertEquals(1, said.size)
        assertTrue(voice.busy)
    }

    @Test
    fun waitsForOtherSpeech() {
        voice.busy = true
        frame(line("Lift out of order"), times = 5)
        assertEquals(emptyList<String>(), said)
        voice.busy = false
        frame(line("Lift out of order"))
        assertEquals(listOf("Lift out of order"), said)
    }

    @Test
    fun leavesOutCutOffSmallDoubtfulAndNoise() {
        frame(
            line("is cut off on the left", left = 0),
            line("cut off on the ri", top = 300, right = 1080),
            line("doubtful", top = 400, confidence = 0.3f),
            OcrLine("tiny print", Box(200, 600, 300, 612), 0.9f),
            line("|_-= a", top = 700),
            line("l", top = 900, confidence = 0.6f),
            times = 5
        )
        assertEquals(emptyList<String>(), said)
        frame(line("7", top = 1000), times = 2)
        assertEquals(listOf("7"), said)
    }

    @Test
    fun aSplitLineIsNotReadAgain() {
        frame(line("Take one capsule three times a day"), times = 2)
        voice.finish()
        frame(line("Take one capsule", right = 500), line("three times a day", left = 520), times = 4)
        assertEquals(1, said.size)
    }

    @Test
    fun longTextIsReadInPartsWithoutGapsOrRepeats() {
        val lines = (0 until 24).map { line("Line ${words[it]} of a long letter about things", top = 200 + it * 60) }
        now += 350
        repeat(12) {
            reader.onFrame(1080, 1920, listOf(block(lines)), now)
            now += 350
            reader.onFrame(1080, 1920, listOf(block(lines)), now)
            now += 350
            voice.finish()
        }
        assertTrue("${said.size} parts", said.size in 3..8)
        assertEquals(lines.joinToString(" ") { it.text }, said.joinToString(" "))
    }

    @Test
    fun neverSkipsALineInsideAParagraph() {
        fun letter(doubt: Float?) = block(
            listOfNotNull(
                line("Please bring a list of the", top = 400),
                doubt?.let { line("medicines that", top = 460, confidence = it) },
                line("you take.", top = 520)
            )
        )

        fun see(b: OcrBlock) {
            now += 350
            reader.onFrame(1080, 1920, listOf(b), now)
        }
        repeat(3) { see(letter(0.4f)) }
        assertEquals(emptyList<String>(), said) // waiting for the middle line
        repeat(2) { see(letter(0.9f)) }
        assertEquals(listOf("Please bring a list of the medicines that you take."), said)
        reader.reset()
        voice.finish()
        repeat(8) { see(letter(0.4f)) } // it never gets clear
        assertEquals("Please bring a list of the medicines that you take.", said.last())
        reader.reset()
        voice.finish()
        see(letter(0.9f))
        see(letter(0.9f))
        assertEquals(3, said.size)
    }

    @Test
    fun aParagraphCutOffAtTheSideIsLeftOutWhole() {
        val b = block(
            listOf(
                line("This is safe", top = 400, right = 700),
                line("only if you do not", top = 460, right = 1079),
                line("heat it.", top = 520, right = 500)
            )
        )
        repeat(10) {
            now += 350
            reader.onFrame(1080, 1920, listOf(b), now)
        }
        assertEquals(emptyList<String>(), said)
    }

    @Test
    fun piecesOfATiltedLineAreJoinedInOrder() {
        // Rising to the right, so the second piece is higher up.
        fun tilted(text: String, left: Int, right: Int, top: Int) = (700 - left / 10 + top).let {
            OcrLine(text, Box(left, it - (right - left) / 10, right, it + 40), 0.9f, slope = -0.1f)
        }
        val pieces =
            listOf(
                tilted("and a list of medicines", 520, 900, 0),
                tilted("Please bring your card", 200, 500, 0),
                tilted("you take.", 200, 350, 60)
            )
        frame(*pieces.toTypedArray(), times = 2)
        assertEquals(listOf("Please bring your card and a list of medicines you take."), said)
    }

    @Test
    fun waitsForAFrameWithEveryLine() {
        val a = line("Do not", top = 400)
        val b = line("enter", top = 460)
        frame(a)
        voice.busy = true
        frame(a, b, times = 2)
        voice.busy = false
        frame(b)
        assertEquals(emptyList<String>(), said)
        frame(a, b)
        assertEquals(listOf("Do not enter"), said)
    }

    @Test
    fun aPriceKeepsItsDish() {
        fun row(i: Int, item: String, price: String, confidence: Float = 0.9f) = (300 + i * 140).let {
            listOf(line(item, it, right = 500, confidence = confidence), line(price, it, left = 700, right = 850))
        }
        val menu = row(0, "Pancakes", "8.50") + row(1, "Two eggs", "7.25", 0.4f) + row(2, "Coffee", "2.50")
        repeat(8) {
            frame(*menu.toTypedArray())
            voice.finish()
        }
        assertEquals("Pancakes 8.50 Two eggs 7.25 Coffee 2.50", said.joinToString(" ").replace("  ", " "))
    }

    @Test
    fun aNutritionLabelIsNamedNotRead() {
        val title = line("Nutrition Facts", top = 300)
        val fat = line("Total Fat Bg 10%", top = 500)
        repeat(4) {
            frame(title, fat)
            voice.finish()
            frame(fat) // the title is missed now and then
        }
        assertEquals(listOf(LiveReader.NUTRITION_LABEL), said)
    }

    @Test
    fun aLineInItsOwnBlockStaysWithItsParagraph() {
        val lines = listOf("The new garden on Oak", "opened on Saturday. Two", "hundred people came.")
        val (a, b, c) = lines.mapIndexed { i, t ->
            line(
                t,
                top = 400 + i * 65,
                confidence = if (i ==
                    0
                ) {
                    0.4f
                } else {
                    0.9f
                }
            )
        }
        repeat(8) { frame(a, b, c) }
        assertEquals(listOf(lines.joinToString(" ")), said)
    }

    @Test
    fun columnsOfProseAreReadOneAfterTheOther() {
        fun column(left: Int, vararg text: String) =
            block(text.mapIndexed { i, t -> line(t, top = 400 + i * 80, left = left, right = left + 300) })
        val page =
            listOf(
                column(200, "The garden on Oak Street", "opened on Saturday. Many people", "came to see the flowers."),
                column(600, "Anyone who wants to help", "can sign up at the", "library on Main Street.")
            )
        repeat(2) {
            now += 350
            reader.onFrame(1080, 1920, page, now)
        }
        assertEquals(
            listOf(
                page.flatMap {
                    it.lines
                }.joinToString(" ") { it.text }
            ),
            said.map { it.replace("  ", " ") }
        )
    }

    @Test
    fun anUncertainFirstParagraphKeepsItsPlace() {
        val first = line("Dear Ms. Taylor", top = 300)
        val rest = listOf(line("Bring your card", top = 600), line("Call the clinic", top = 800))
        frame(first.copy(confidence = 0.4f), rest[0], rest[1])
        frame(first, rest[0], rest[1])
        assertEquals(emptyList<String>(), said)
        frame(first, rest[0], rest[1])
        assertEquals(listOf("Dear Ms. Taylor  Bring your card  Call the clinic"), said)
    }

    @Test
    fun noticesTextTooSmallToRead() {
        fun tiny(top: Int) = OcrLine("tiny print here", Box(200, top, 400, top + 10), 0.8f)
        frame(line("Big title"), tiny(1200), tiny(1260), times = 2)
        assertEquals(listOf("Big title"), said)
        assertTrue(reader.leftOut(now))
        frame(line("Big title"), times = 2)
        assertTrue(!reader.leftOut(now))
    }

    @Test
    fun ohAndZeroAreTheSame() {
        frame(line("Qty: 30 Refills: o"), times = 2)
        voice.finish()
        frame(line("Qty: 30 Refills: 0"), times = 4)
        assertEquals(listOf("Qty: 30 Refills: 0"), said)
    }

    @Test
    fun tableRowsAreReadAcross() {
        val cells =
            listOf("Coffee" to "2.50", "Tea" to "2.00", "Juice" to "3.50").flatMapIndexed { i, (item, price) ->
                val top = 300 + i * 140
                listOf(line(item, top, right = 400), line(price, top, left = 700, right = 850))
            }
        frame(*cells.toTypedArray(), times = 2)
        assertEquals(listOf("Coffee 2.50  Tea 2.00  Juice 3.50"), said)
        voice.finish()
        frame(*cells.toTypedArray(), times = 5)
        assertEquals(1, said.size)
    }

    @Test
    fun hushStaysQuietUntilSomethingNew() {
        val lines = (0 until 24).map { line("Line ${words[it]} of a long letter about things", top = 200 + it * 60) }
        frame(*lines.toTypedArray(), times = 2)
        reader.hush()
        voice.finish()
        frame(*lines.toTypedArray(), times = 10)
        assertEquals(1, said.size)
        frame(line("Reception"), times = 2)
        assertEquals("Reception", said.last())
    }

    @Test
    fun textCutOffByAnotherMessageIsReadAgain() {
        frame(line("Mind the step"), times = 2)
        reader.takeBack()
        voice.finish()
        frame(line("Mind the step"))
        assertEquals(listOf("Mind the step", "Mind the step"), said)
    }

    private companion object {
        val words =
            (
                "apple bridge candle dragon engine forest garden hammer island jacket kettle ladder " +
                    "mirror needle orange pepper quarry ribbon saddle temple urchin violin window yellow"
                ).split(" ")
    }
}
