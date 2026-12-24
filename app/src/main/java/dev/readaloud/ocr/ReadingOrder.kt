package dev.readaloud.ocr

/**
 * Puts recognized blocks into the order a person would read them, and turns them into text.
 *
 * Recursive XY-cut: split the page at horizontal gaps (read top to bottom); split each band at
 * vertical gaps (read left to right). A band whose sides line up row by row (a menu, a price
 * list, a table) is read across, row by row, instead of column by column.
 */
object ReadingOrder {
    /** Drops lines that are almost certainly noise: no letters or digits, or very low confidence. */
    fun clean(blocks: List<OcrBlock>): List<OcrBlock> = blocks
        .map { b -> b.copy(lines = b.lines.filter { keep(it) }) }
        .filter { it.lines.isNotEmpty() }

    private fun keep(l: OcrLine): Boolean {
        val alnum = l.text.count { it.isLetterOrDigit() }
        if (alnum == 0) return false
        val c = l.confidence
        if (c != null && c < 0.35f) return false
        return !(alnum == 1 && l.text.trim().length == 1 && (c ?: 1f) < 0.6f)
    }

    /** Ordered paragraphs: each is the lines of one block, or one table row. */
    fun order(blocks: List<OcrBlock>): List<List<OcrLine>> = cut(blocks)

    fun toText(paragraphs: List<List<OcrLine>>): String {
        val texts = paragraphs.map { joinLines(it.map { l -> l.text.trim() }) }.filter { it.isNotEmpty() }
        val sb = StringBuilder()
        for (t in texts) {
            when {
                sb.isEmpty() -> sb.append(t)

                // A sentence that runs on into the next block: "Take one capsule by mouth" /
                // "three times a day." Join, so speech doesn't pause mid-sentence.
                sb.last() !in ".!?:;" && t.first().isLowerCase() -> sb.append('\n').append(t)

                else -> sb.append("\n\n").append(t)
            }
        }
        return sb.toString()
    }

    /** Joins a block's lines; words hyphenated across lines are rejoined ("infor-" + "mation"). */
    fun joinLines(lines: List<String>): String {
        val sb = StringBuilder()
        for (line in lines.filter { it.isNotEmpty() }) {
            if (sb.isEmpty()) {
                sb.append(line)
            } else if (sb.endsWith("-") && sb.length > 1 && sb[sb.length - 2].isLetter() && line[0].isLowerCase()) {
                sb.setLength(sb.length - 1)
                sb.append(line)
            } else {
                sb.append('\n').append(line)
            }
        }
        return sb.toString()
    }

    private fun cut(blocks: List<OcrBlock>): List<List<OcrLine>> {
        if (blocks.size <= 1) return blocks.map { it.lines }
        val bands = split(blocks, horizontal = true)
        if (bands.size > 1) return bands.flatMap { cut(it) }
        val cols = split(blocks, horizontal = false)
        if (cols.size > 1) {
            return if (looksLikeTable(cols)) rows(cols.flatten()) else cols.flatMap { cut(it) }
        }
        // Overlapping both ways: nothing to cut; top to bottom, then left to right.
        return blocks.sortedWith(compareBy({ it.box.top }, { it.box.left })).map { it.lines }
    }

    /**
     * Splits at gaps in the projection onto one axis. Horizontal: groups separated by a band of
     * empty rows. Vertical: groups separated by a band of empty columns.
     */
    private fun split(blocks: List<OcrBlock>, horizontal: Boolean): List<List<OcrBlock>> {
        val sorted = blocks.sortedBy { if (horizontal) it.box.top else it.box.left }
        val groups = mutableListOf(mutableListOf(sorted.first()))
        var end = sorted.first().box.let { if (horizontal) it.bottom else it.right }
        for (b in sorted.drop(1)) {
            val start = if (horizontal) b.box.top else b.box.left
            // A small tolerance: OCR boxes of neighboring lines often touch or overlap slightly.
            val tolerance = if (horizontal) (b.box.height / 8) else 0
            if (start > end - tolerance) groups += mutableListOf(b) else groups.last() += b
            end = maxOf(end, if (horizontal) b.box.bottom else b.box.right)
        }
        return groups
    }

    /**
     * Columns whose lines mostly sit on shared rows, with loose row spacing: read across.
     * Two columns of paragraph text also line up row by row, but their lines are tightly spaced
     * (gap under half a line height); menu and table rows are spaced further apart. Columns that
     * all have several words to a line are always paragraphs: table cells are short.
     */
    private fun looksLikeTable(cols: List<List<OcrBlock>>): Boolean {
        val lines = cols.map { c -> c.flatMap { it.lines }.sortedBy { it.box.top } }
        if (lines.all { c -> c.size > 1 && c.map { words(it.text) }.sorted()[c.size / 2] >= PROSE_WORDS }) return false
        val first = lines.first()
        val others = lines.drop(1).flatten()
        val paired =
            first.count { l ->
                others.any { o -> l.box.verticalOverlap(o.box) > minOf(l.box.height, o.box.height) / 2 }
            }
        if (paired < first.size * 0.6) return false
        if (first.size < 2) return true // a single row: "Coffee   2.50"
        val gaps = first.zipWithNext { a, b -> b.box.top - a.box.bottom }.sorted()
        val heights = first.map { it.box.height }.sorted()
        return gaps[gaps.size / 2] >= heights[heights.size / 2] / 2
    }

    private fun words(text: String) = text.trim().split(' ').size

    private const val PROSE_WORDS = 4

    /** Groups lines into rows by vertical overlap; each row is read left to right. */
    private fun rows(blocks: List<OcrBlock>): List<List<OcrLine>> {
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (l in blocks.flatMap { it.lines }.sortedBy { it.box.centerY }) {
            val row = rows.lastOrNull()
            if (row != null && row.any { it.box.verticalOverlap(l.box) > minOf(it.box.height, l.box.height) / 2 }) {
                row += l
            } else {
                rows += mutableListOf(l)
            }
        }
        // One paragraph per row, with its cells on one line ("Coffee 2.50").
        return rows.map { r ->
            val cells = r.sortedBy { it.box.left }
            listOf(
                OcrLine(
                    cells.joinToString(" ") { it.text.trim() },
                    Box(
                        cells.minOf {
                            it.box.left
                        },
                        cells.minOf { it.box.top },
                        cells.maxOf { it.box.right },
                        cells.maxOf { it.box.bottom }
                    )
                )
            )
        }
    }
}
