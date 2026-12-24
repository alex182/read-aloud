package dev.readaloud.ocr

/**
 * Repairs for text found in a camera frame, where the phone is rarely held level: a tilted line
 * has a box far taller than its letters, and is often split into pieces that then get read in the
 * wrong order. Plain Kotlin.
 */
object FrameText {
    /** [blocks] as if the text were level, with the pieces of each line joined up again. */
    fun tidy(blocks: List<OcrBlock>, width: Int): List<OcrBlock> {
        val slope = slope(blocks.flatMap { it.lines })
        val level =
            blocks.flatMapIndexed { i, b -> b.lines.map { Piece(i, level(it, slope, width / 2)) } }
        return paragraphs(join(level)).map { lines -> OcrBlock(lines, lines.map { it.box }.reduce(::around)) }
    }

    /** Lines of one block, and lines close under each other that were put in different blocks. */
    private fun paragraphs(pieces: List<Piece>): List<List<OcrLine>> {
        val groups = mutableListOf<MutableList<Piece>>()
        for (p in pieces.sortedBy { it.line.box.top }) {
            val mine = groups.filter { g -> g.any { it.block == p.block || under(it.line.box, p.line.box) } }
            groups.removeAll(mine)
            groups += (mine.flatten() + p).toMutableList()
        }
        return groups.map { g -> g.map { it.line }.sortedBy { it.box.top } }
    }

    private fun under(a: Box, b: Box): Boolean {
        val small = minOf(a.height, b.height)
        val gap = b.top - a.bottom
        return maxOf(a.height, b.height) < small * 1.4f &&
            kotlin.math.abs(a.left - b.left) < small * 1.5f &&
            gap > -small / 2 &&
            gap < small * 0.7f
    }

    /** "Refills: o" */
    private val ZERO = Regex("""(:\s*)[oO](?=\s|$)""")

    private class Piece(val block: Int, val line: OcrLine)

    /** The middle slope, counting long lines for more: short ones give a poor measure. */
    private fun slope(lines: List<OcrLine>): Float {
        val sorted = lines.sortedBy { it.slope }
        var left = sorted.sumOf { it.box.width } / 2
        for (l in sorted) {
            left -= l.box.width
            if (left <= 0) return l.slope
        }
        return 0f
    }

    private fun level(l: OcrLine, slope: Float, middle: Int): OcrLine {
        val b = l.box
        val center = b.centerY - slope * ((b.left + b.right) / 2 - middle)
        // The box of a tilted line is taller than the line by its rise.
        val height = (b.height - kotlin.math.abs(l.slope) * b.width).coerceAtLeast(b.height / 4f)
        return l.copy(
            text = l.text.replace(ZERO) { it.groupValues[1] + "0" },
            box = Box(b.left, (center - height / 2).toInt(), b.right, (center + height / 2).toInt()),
            slope = 0f
        )
    }

    private fun join(pieces: List<Piece>): List<Piece> {
        val out = mutableListOf<Piece>()
        for (p in pieces.sortedBy { it.line.box.left }) {
            val i = out.indexOfLast { follows(it.line.box, p.line.box) }
            if (i < 0) {
                out += p
                continue
            }
            val a = out[i].line
            val b = p.line
            val confidence = listOfNotNull(a.confidence, b.confidence).minOrNull()
            out[i] =
                Piece(
                    minOf(out[i].block, p.block),
                    OcrLine("${a.text.trim()} ${b.text.trim()}", around(a.box, b.box), confidence)
                )
        }
        return out
    }

    /** [b] carries on the line [a], a word space away. Columns and prices are further apart. */
    private fun follows(a: Box, b: Box): Boolean {
        val small = minOf(a.height, b.height)
        val gap = b.left - a.right
        return maxOf(a.height, b.height) < small * 1.6f &&
            a.verticalOverlap(b) > small * 0.6f &&
            gap > -small / 2 &&
            gap < small
    }

    private fun around(a: Box, b: Box) =
        Box(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
}
