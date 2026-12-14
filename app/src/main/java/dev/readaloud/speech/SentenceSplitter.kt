package dev.readaloud.speech

/**
 * Splits text into sentences for speech, so that playback can start after the first one is
 * synthesized and the reader can step sentence by sentence.
 *
 * - A blank line always ends a sentence (OCR blocks are joined with blank lines).
 * - Other line breaks are spaces: OCR wraps lines mid-sentence.
 * - . ! ? and … end a sentence when followed by a space, unless the word is a known abbreviation
 *   or a single letter (initials).
 * - Very long sentences are cut at the last comma / semicolon / space before [maxLength], so the
 *   wait before speech starts stays short.
 */
object SentenceSplitter {
    private val abbreviations =
        setOf(
            "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "mt", "ft", "no", "vs", "etc", "e.g", "i.e",
            "approx", "dept", "inc", "ltd", "co", "ave", "blvd", "rd", "jan", "feb", "mar", "apr", "jun", "jul",
            "aug", "sep", "sept", "oct", "nov", "dec", "mon", "tue", "wed", "thu", "fri", "sat", "sun", "oz",
            "lb", "lbs", "tbsp", "tsp", "min", "max", "fig", "vol", "pg", "p"
        )

    fun split(text: String, maxLength: Int = 220): List<String> = text
        .replace("\r\n", "\n")
        .split(Regex("""\n\s*\n"""))
        .map { it.replace(Regex("""\s+"""), " ").trim() }
        .filter { it.isNotEmpty() }
        .flatMap { splitParagraph(it) }
        .flatMap { chop(it, maxLength) }

    private fun splitParagraph(p: String): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        var i = 0
        while (i < p.length) {
            val c = p[i]
            if (c == '.' || c == '!' || c == '?' || c == '…') {
                var end = i + 1
                // Keep closing quotes/brackets and repeated punctuation with the sentence.
                while (end < p.length && p[end] in ".!?…\"')]”’") end++
                val atBoundary = end >= p.length || p[end] == ' '
                if (atBoundary && !(c == '.' && isAbbreviation(p, start, i))) {
                    out += p.substring(start, end).trim()
                    start = end
                }
                i = end
            } else {
                i++
            }
        }
        if (start < p.length) p.substring(start).trim().takeIf { it.isNotEmpty() }?.let { out += it }
        return out
    }

    private fun isAbbreviation(p: String, sentenceStart: Int, dot: Int): Boolean {
        var s = dot
        while (s > sentenceStart && !p[s - 1].isWhitespace()) s--
        val word = p.substring(s, dot).trimStart('(', '"', '\'').lowercase()
        if (word.length == 1 && word[0].isLetter()) return true // initials: "J. Smith"
        if (word.isNotEmpty() && word.all { it.isDigit() }) {
            // "1. Mix the flour" in a numbered list is a boundary; "3.5" never reaches here.
            return false
        }
        return word in abbreviations
    }

    private fun chop(s: String, maxLength: Int): List<String> {
        if (s.length <= maxLength) return listOf(s)
        val out = mutableListOf<String>()
        var rest = s
        while (rest.length > maxLength) {
            val window = rest.substring(0, maxLength)
            val cut =
                listOf(window.lastIndexOf(", "), window.lastIndexOf("; "), window.lastIndexOf(": "))
                    .maxOrNull()
                    ?.takeIf { it > maxLength / 3 }
                    ?.plus(1)
                    ?: window.lastIndexOf(' ').takeIf { it > 0 }
                    ?: maxLength
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }
}
