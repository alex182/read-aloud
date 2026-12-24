package dev.readaloud.ocr

import kotlin.math.hypot

/**
 * Looks for a word, number or short phrase in camera frames and says where it is, so the phone can
 * be pointed at it. Plain Kotlin, called from one thread; times are in milliseconds.
 */
class WordFinder(val wanted: String, start: Long) {
    private class Sighting(val text: String, val box: Box, val where: String, val level: Float, val at: Long)

    private var last: Sighting? = null
    private var hits = 0
    private var found = false
    private var saidAt = start
    private var saidWhere = ""

    /** What to say if asked now. */
    fun status(now: Long): String {
        val s = last?.takeIf { found && now - it.at <= LOST } ?: return "Looking for $wanted."
        return "${s.text}. ${s.where}."
    }

    /** How near the middle of the picture, and how large, the word is: 0 to 1. Null when it is not in view. */
    fun level(now: Long): Float? = last?.takeIf { found && now - it.at <= AGREE_WITHIN }?.level

    /** Where in the frame the word is, or null when it is not in view. */
    fun box(now: Long): Box? = last?.takeIf { found && now - it.at <= AGREE_WITHIN }?.box

    /** Returns something to say, or null. Directions are within [view], the part of the frame on screen. */
    fun onFrame(
        width: Int,
        height: Int,
        blocks: List<OcrBlock>,
        now: Long,
        view: Box = Box(0, 0, width, height)
    ): String? {
        val match = find(wanted, width, blocks)
        val before = last
        if (match == null) return missing(now, before)
        val (text, box) = match
        hits = if (before != null && now - before.at <= AGREE_WITHIN) hits + 1 else 1
        val inView = Box(box.left - view.left, box.top - view.top, box.right - view.left, box.bottom - view.top)
        last =
            Sighting(
                text,
                box,
                where(inView, view.width, view.height),
                level(inView, view.width, view.height),
                now
            )
        val s = last!!
        if (!found) {
            // Once may be a misreading.
            if (hits < 2) return null
            found = true
            return say("Found. ${s.text}. ${s.where}.", s.where, now)
        }
        if (s.where == saidWhere || now - saidAt < SAY_AGAIN) return null
        return say("${s.where}.", s.where, now)
    }

    private fun missing(now: Long, before: Sighting?): String? {
        if (found) {
            if (before != null && now - before.at <= LOST) return null
            found = false
            hits = 0
            val at = before?.where?.takeIf { it != MIDDLE }
            return say(if (at == null) "Lost it." else "Lost it. It was ${at.lowercase()}.", "", now)
        }
        return if (now - saidAt >= REMIND) say("Still looking for $wanted.", "", now) else null
    }

    private fun say(text: String, where: String, now: Long): String {
        saidAt = now
        saidWhere = where
        return text
    }

    companion object {
        const val MIDDLE = "Straight ahead"
        private const val AGREE_WITHIN = 1_200L
        private const val LOST = 2_500L
        private const val SAY_AGAIN = 2_500L
        private const val REMIND = 12_000L
        private val WORD = Regex("""[\p{L}\p{N}]+""")

        private class Word(val text: String, val box: Box, val line: OcrLine)

        private fun words(text: String) = WORD.findAll(text.lowercase()).map { plain(it.value) }.toList()

        /** In numbers, letters that look like digits become digits: "B1O" and "b10" are the same. */
        private fun plain(w: String) =
            if (w.any(Char::isDigit)) w.replace('o', '0').replace('l', '1').replace('i', '1') else w

        /** Short words and numbers must be exact: gate 12 is not gate 13. Longer ones may be misread a little. */
        private fun same(a: String, b: String): Boolean {
            if (a == b) return true
            if (a.length < 5 || a.any(Char::isDigit) || b.any(Char::isDigit)) return false
            return LiveReader.similarity(a, b) >= 0.8f
        }

        /** The same for a whole picture, [width] wide. */
        fun find(wanted: String, width: Int, blocks: List<OcrBlock>): Pair<String, Box>? =
            find(wanted, FrameText.tidy(ReadingOrder.clean(blocks), width).flatMap { it.lines })

        /** Where [wanted] is, with the text of the line it is on. */
        internal fun find(wanted: String, lines: List<OcrLine>): Pair<String, Box>? {
            val query = words(wanted)
            if (query.isEmpty()) return null
            val all = lines.map { l ->
                WORD.findAll(l.text.lowercase()).map { m ->
                    // About where the word is along its line.
                    val perLetter = l.box.width.toFloat() / l.text.length
                    val left = l.box.left + (m.range.first * perLetter).toInt()
                    val right = l.box.left + ((m.range.last + 1) * perLetter).toInt()
                    Word(plain(m.value), Box(left, l.box.top, right, l.box.bottom), l)
                }.toList()
            }
            val inOneLine =
                all.flatMap { ws -> ws.windowed(query.size) }
                    .filter { ws -> ws.indices.all { same(query[it], ws[it].text) } }
            // "Gate12" printed as one word.
            val joined = query.joinToString("")
            val asOne = if (query.size <
                2
            ) {
                emptyList()
            } else {
                all.flatten().filter { it.text == plain(joined) }.map(::listOf)
            }
            val best = (inOneLine + asOne).maxByOrNull { it.first().box.height } ?: apart(query, all.flatten())
            if (best == null) return null
            val text = best.map { it.line }.distinct().joinToString(" ") { it.text.trim() }.trimEnd('.')
            return text to best.map { it.box }.reduce(::around)
        }

        /** "GATE" in small letters with a large "12" beside or under it. */
        private fun apart(query: List<String>, words: List<Word>): List<Word>? {
            if (query.size < 2) return null
            for (first in words.filter { same(query[0], it.text) }) {
                val chain = mutableListOf(first)
                for (q in query.drop(1)) {
                    val next = words.firstOrNull { it !in chain && same(q, it.text) && near(chain.last().box, it.box) }
                    chain += next ?: break
                }
                if (chain.size == query.size) return chain
            }
            return null
        }

        private fun near(a: Box, b: Box): Boolean {
            val reach = maxOf(a.height, b.height)
            val across = maxOf(a.left, b.left) - minOf(a.right, b.right)
            val down = maxOf(a.top, b.top) - minOf(a.bottom, b.bottom)
            return across < reach && down < reach
        }

        private fun around(a: Box, b: Box) =
            Box(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))

        private fun where(b: Box, width: Int, height: Int): String {
            val x = (b.left + b.right) / 2f / width
            val y = b.centerY.toFloat() / height
            val side = if (x < 0.33f) {
                "to the left"
            } else if (x > 0.67f) {
                "to the right"
            } else {
                null
            }
            val level = if (y < 0.3f) {
                "up"
            } else if (y > 0.7f) {
                "down"
            } else {
                null
            }
            return listOfNotNull(level, side).joinToString(" and ").replaceFirstChar(Char::uppercase).ifEmpty { MIDDLE }
        }

        private fun level(b: Box, width: Int, height: Int): Float {
            val off = hypot((b.left + b.right) / 2f / width - 0.5f, b.centerY.toFloat() / height - 0.5f)
            val centered = (1 - off / 0.7f).coerceIn(0f, 1f)
            val large = (b.height.toFloat() / height / 0.08f).coerceIn(0f, 1f)
            return 0.6f * centered + 0.4f * large
        }
    }
}
