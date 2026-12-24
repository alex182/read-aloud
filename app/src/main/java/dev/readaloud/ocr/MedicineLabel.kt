package dev.readaloud.ocr

/**
 * Puts the important parts of a medicine label first: on a prescription label the medicine, the
 * directions, refills, quantity and expiry; on an over-the-counter "Drug Facts" panel the active
 * ingredient, uses and directions, then the warnings.
 *
 * It only moves lines. The words are as recognized: nothing is corrected, guessed or left out
 * (except a repeated "Drug Facts" title). A medicine or directions line that isn't clear is said
 * to be, and one that wasn't found is said to be missing. Plain Kotlin.
 */
object MedicineLabel {
    const val TITLE = "Prescription label."
    const val NO_NAME = "Medicine name not found."
    const val NO_DIRECTIONS = "Directions not found."
    const val UNCLEAR_NAME = "The medicine name is not clear:"
    const val UNCLEAR_DIRECTIONS = "The directions are not clear:"
    const val CHECK = "Take another picture, or ask your pharmacist."

    private val strength =
        Regex("""(?i)\b[\dOol][\dOol.,]*\s?(mg|mcg|g|ml|units?|iu|meq|%)(?![\p{L}\d])""")
    private val quantity = Regex("""(?i)\b(qty|quantity)\b""")
    private val refills = Regex("""(?i)\brefills?\b""")
    private val expiry = Regex("""(?i)\b(discard (after|by)|use (before|by)|expires?|exp\.? ?(date|:|\d))""")
    private val rxNumber = Regex("""(?i)\brx\s*(#|no|num|number)?[.:#\s]*\d{4,}""")
    private val fields = listOf(refills, quantity, expiry)

    private val directionsStart =
        Regex(
            """(?i)^\W*((directions?|sig)\W+)?(take|give|use|apply|inject|inhale|instill|place|chew|dissolve|""" +
                """insert|spray|swallow|drink|put|administer|mix)\b(?!\s+(before|by)\b)"""
        )
    private val dosing =
        Regex(
            """(?i)\b(mouth|tablets?|capsules?|caps?|tabs?|puffs?|drops?|sprays?|patch|daily|day|night|bedtime|""" +
                """hours?|needed|times|once|twice|ml|teaspoons?|skin|area|eyes?|ears?|units?)\b"""
        )

    /** Lines that are something else, right under the directions. */
    private val notDirections =
        Regex("""(?i)^\W*(dr\b|prescribe[rd]|pharmacy|rx\b|date|filled|phone|tel\b|mfr|mfg|ndc|generic for|orig)""")
    private val notName =
        Regex(
            """(?i)\b(pharmacy|street|avenue|suite|phone|patient|take|do|not|more|than|every|each|if|by|up|""" +
                """dose|doses|maximum|max|daily|warning|contains)\b"""
        )

    /** [paragraphs] from [ReadingOrder.order], rearranged, or null if this isn't a medicine label. */
    fun read(paragraphs: List<List<OcrLine>>, source: List<OcrLine> = paragraphs.flatten()): List<List<OcrLine>>? =
        drugFacts(paragraphs) ?: prescription(paragraphs, source)

    private fun prescription(paragraphs: List<List<OcrLine>>, source: List<OcrLine>): List<List<OcrLine>>? {
        val lines = paragraphs.flatten()
        val start = lines.indexOfFirst { directionsStart.containsMatchIn(it.text) }
            .takeIf { i -> i >= 0 && (i..i + 1).any { dosing.containsMatchIn(lines.getOrNull(it)?.text.orEmpty()) } }
        val name = name(lines, start)
        val signs =
            listOf(quantity, refills, rxNumber).count { r -> lines.any { r.containsMatchIn(it.text) } }
        val known = listOfNotNull(start, name.takeIf { it.isNotEmpty() }).size
        if (signs == 0 || known == 0 || signs + known < 3) return null

        val directions = if (start == null) emptyList() else directions(lines, start, name)
        val out = mutableListOf(said(TITLE, lines.first()))
        val used = (name + directions).toMutableSet()
        var check = false

        fun part(part: List<OcrLine>, missing: String, unclear: String) {
            if (part.isEmpty()) {
                out += said(missing, lines.first())
                check = true
                return
            }
            if (part.any { !clear(it, source) }) {
                out += said(unclear, part.first())
                check = true
            }
            // Keep the paragraphs, so the voice pauses where the label does.
            out += paragraphs.map { p -> p.filter { it in part } }.filter { it.isNotEmpty() }
        }
        part(name, NO_NAME, UNCLEAR_NAME)
        part(directions, NO_DIRECTIONS, UNCLEAR_DIRECTIONS)
        if (check) out += said(CHECK, lines.first())
        for (f in fields) {
            for (l in lines) {
                if (l !in used && f.containsMatchIn(l.text)) {
                    out += listOf(l)
                    used += l
                }
            }
        }
        out += paragraphs.map { p -> p.filter { it !in used } }.filter { it.isNotEmpty() }
        return out
    }

    /** The line with the strength ("500 MG"), with the line above if the name is there. */
    private fun name(lines: List<OcrLine>, start: Int?): List<OcrLine> {
        for ((i, l) in lines.withIndex()) {
            val amount = strength.find(l.text) ?: continue
            val field = fields.any { it.containsMatchIn(l.text) } || directionsStart.containsMatchIn(l.text)
            val inDirections = start != null && i > start && dosing.containsMatchIn(l.text.take(amount.range.first))
            if (field || inDirections) continue
            if (hasName(l.text.take(amount.range.first))) return listOf(l)
            val above = lines.getOrNull(i - 1) ?: continue
            val other = directionsStart.containsMatchIn(above.text) || notDirections.containsMatchIn(above.text) ||
                fields.any { it.containsMatchIn(above.text) }
            if (!other && hasName(above.text) && close(above, l)) return listOf(above, l)
        }
        return emptyList()
    }

    private fun hasName(text: String) = Regex("""\p{L}{4,}""").containsMatchIn(text) && !notName.containsMatchIn(text)

    /** From [start] on, until something else begins. Rather a line too many than one too few. */
    private fun directions(lines: List<OcrLine>, start: Int, name: List<OcrLine>): List<OcrLine> {
        val out = mutableListOf(lines[start])
        for (l in lines.drop(start + 1)) {
            val other = l in name || notDirections.containsMatchIn(l.text) || rxNumber.containsMatchIn(l.text) ||
                fields.any { it.containsMatchIn(l.text) }
            if (other || !close(out.last(), l)) break
            out += l
        }
        return out
    }

    /** [b] is right under [a]: less than two lines of space between them, and side by side in width. */
    private fun close(a: OcrLine, b: OcrLine): Boolean {
        val across = minOf(a.box.right, b.box.right) - maxOf(a.box.left, b.box.left)
        return across > 0 && b.box.top - a.box.bottom < 2 * maxOf(a.box.height, b.box.height)
    }

    /** Recognized with confidence, and with no letters inside its numbers ("5OO MG"). */
    private fun clear(l: OcrLine, source: List<OcrLine>): Boolean {
        // A table row made by ReadingOrder has no confidence of its own: use its cells'.
        val parts = source.filter { it === l || (l.confidence == null && it.text.trim() in l.text) }
        val lowest = parts.mapNotNull { it.confidence }.minOrNull() ?: 1f
        return lowest >= SURE && strength.findAll(l.text).none { m -> m.value.first() in "Ool" || MIXED in m.value }
    }

    private val MIXED = Regex("""\d[Ool]|[Ool]\d""")

    private operator fun String.contains(r: Regex) = r.containsMatchIn(this)

    private fun said(text: String, at: OcrLine) = listOf(OcrLine(text, at.box))

    private enum class Part(val heading: Regex) {
        ACTIVE(Regex("""(?i)^\W*active ingredient""")),
        USES(Regex("""^\W*(Uses\b|USES\b|Use\W*$)""")),
        WARNINGS(Regex("""(?i)^\W*warnings?\b""")),
        DIRECTIONS(Regex("""(?i)^\W*directions\b""")),
        OTHER(Regex("""(?i)^\W*(other information|inactive ingredient|questions\b)"""))
    }

    private val factsTitle = Regex("""(?i)^\W*drug\s*facts\b""")

    /** An over-the-counter panel. Its headings are set by law, so they can be relied on. */
    private fun drugFacts(paragraphs: List<List<OcrLine>>): List<List<OcrLine>>? {
        if (paragraphs.none { p -> p.any { factsTitle.containsMatchIn(it.text) } }) return null
        // Null: before the first heading.
        val parts = linkedMapOf<Part?, MutableList<List<OcrLine>>>(null to mutableListOf())
        var part: Part? = null
        var titled = false
        for (p in paragraphs) {
            var lines = mutableListOf<OcrLine>()

            fun flush() {
                if (lines.isNotEmpty()) parts.getOrPut(part) { mutableListOf() } += lines
                lines = mutableListOf()
            }
            for (l in p) {
                if (factsTitle.containsMatchIn(l.text)) {
                    if (titled) continue
                    titled = true
                }
                val next = Part.entries.firstOrNull { it.heading.containsMatchIn(l.text) }
                if (next != null) {
                    // The same heading twice: the columns were probably mixed up. Leave it as printed.
                    if (next != Part.OTHER && next in parts) return null
                    flush()
                    part = next
                }
                lines += l
            }
            flush()
        }
        if (Part.DIRECTIONS !in parts || Part.WARNINGS !in parts) return null
        return listOf(null, Part.ACTIVE, Part.USES, Part.DIRECTIONS, Part.WARNINGS, Part.OTHER)
            .flatMap { parts[it].orEmpty() }
    }

    private const val SURE = 0.7f
}
