package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingOrderTest {
    private fun line(t: String, l: Int, top: Int, r: Int, h: Int = 40, c: Float? = null) =
        OcrLine(t, Box(l, top, r, top + h), c)

    private fun block(vararg lines: OcrLine) = OcrBlock(
        lines.toList(),
        Box(
            lines.minOf {
                it.box.left
            },
            lines.minOf { it.box.top },
            lines.maxOf { it.box.right },
            lines.maxOf { it.box.bottom }
        )
    )

    private fun text(vararg blocks: OcrBlock) =
        ReadingOrder.toText(ReadingOrder.order(ReadingOrder.clean(blocks.toList())))

    @Test
    fun topToBottomRegardlessOfInputOrder() {
        val a = block(line("First", 0, 0, 300))
        val b = block(line("Second", 0, 100, 300))
        assertEquals("First\n\nSecond", text(b, a))
    }

    @Test
    fun twoColumnsReadColumnByColumn() {
        val title = block(line("Title", 0, 0, 1000, 60))
        val left = block(line("Left one", 0, 100, 450), line("left two", 0, 150, 450), line("left three", 0, 200, 450))
        val right = block(line("Right one", 550, 100, 1000), line("right two", 550, 150, 1000))
        assertEquals("Title\n\nLeft one\nleft two\nleft three\n\nRight one\nright two", text(right, left, title))
    }

    @Test
    fun menuIsReadRowByRow() {
        val names = block(line("Pancakes", 0, 100, 300), line("Coffee", 0, 200, 300))
        val prices = block(line("8.50", 800, 102, 900), line("2.50", 800, 201, 900))
        assertEquals("Pancakes 8.50\n\nCoffee 2.50", text(prices, names))
    }

    @Test
    fun separateRowBlocksOfAMenu() {
        // ML Kit often returns each cell as its own block.
        val b =
            listOf(
                block(line("Pancakes", 0, 100, 300)),
                block(line("8.50", 800, 102, 900)),
                block(line("Coffee", 0, 200, 300)),
                block(line("2.50", 800, 199, 900))
            )
        assertEquals("Pancakes 8.50\n\nCoffee 2.50", ReadingOrder.toText(ReadingOrder.order(b)))
    }

    @Test
    fun hyphenatedWordsAreRejoined() {
        assertEquals("the infor-\nmation".replace("-\n", ""), ReadingOrder.joinLines(listOf("the infor-", "mation")))
        assertEquals("Self-\nService", ReadingOrder.joinLines(listOf("Self-", "Service")))
    }

    @Test
    fun noiseIsDropped() {
        val good = block(line("Exit", 0, 0, 200))
        val noise = block(line("|~", 0, 100, 50), line("x", 0, 150, 20, c = 0.2f))
        assertEquals("Exit", text(good, noise))
    }

    @Test
    fun sentenceRunningIntoNextBlockIsJoined() {
        val a = block(line("Take one capsule by mouth", 0, 0, 600))
        val b = block(line("three times a day.", 0, 120, 600))
        val c = block(line("Do not drive.", 0, 240, 600))
        assertEquals("Take one capsule by mouth\nthree times a day.\n\nDo not drive.", text(a, b, c))
    }
}
