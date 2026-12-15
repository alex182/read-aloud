package dev.readaloud.ocr

import kotlin.math.abs

/**
 * Reads a US Nutrition Facts label nutrient by nutrient: "Sodium 160mg, 7%".
 *
 * The percentages stand far to the right of the names, so on a tilted or curved package they line
 * up with the wrong row unless the tilt is taken out first. Lines that run the width of the label
 * (the title, the footnote) give the height difference between its two sides. Each column of
 * values is then nudged to where it fits the rows best, using the fact that a percentage must
 * roughly equal the amount over the daily value.
 *
 * A value that can't be read or placed is said to be unclear, never guessed.
 */
object NutritionLabel {
    private enum class Kind { AMOUNT, PERCENT, NUMBER }

    private class Value(val kind: Kind, val text: String, val left: Double, val right: Double) {
        val number = text.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
        val centerX get() = (left + right) / 2
    }

    /** One nutrient on the label and the values found for it. */
    private class Row(val nutrient: Nutrient, val line: OcrLine, val left: Double, val y: Double) {
        val values = mutableListOf<Value>()
    }

    private class ValueLine(val line: OcrLine, val values: List<Value>, val y: Double)

    private const val NUMBER = """[\dOoIil|]+(?:[.,][\dOo]+)?"""
    private val value =
        Regex("""(?<![\p{L}\d.,/])(<\s*|[Ll]ess than\s+)?($NUMBER)\s*(mcg|mcq|meg|mg|mng|rng|mq|g|%)?(?![\p{L}\d/])""")
    private val filler = Regex("""(?i)\b(dv|daily value|includes?|incl|of|and)\b""")
    private val amountPer = Regex("""(?i)^\W*amount\s+per\b""")

    /** "8 servings per container", but not the column headings "Per serving Per container". */
    private val servingsPer = Regex("""(?i)^(?!\W*per\b).*servings?\s+per""")
    private val ingredients = Regex("""(?i)^\W*(ingredients?|contains|allergens?)\b""")

    /**
     * The label as paragraphs, then any other text in the picture; null if this is not a label.
     * The facts named in [first] ("Sodium", "Calories") come before the others, in that order, and
     * are said to be missing if the label doesn't have them or they couldn't be read.
     */
    fun read(blocks: List<OcrBlock>, first: List<String> = emptyList()): List<List<OcrLine>>? {
        val lines = blocks.flatMap { it.lines }
        val title = lines.firstOrNull { hasWords(it.text, "nutrition", "facts") }
        val heading = lines.filter { isDailyValueHeading(it.text) }
        val slope = slope(lines.filter { title == null || it.box.bottom >= title.box.top })
        fun level(l: OcrLine, x: Double = l.centerX) = l.box.centerY - slope * x

        val top = title?.let { level(it) } ?: Double.NEGATIVE_INFINITY
        val rows = lines.filter { level(it) >= top }.flatMap { rowsIn(it, level(it)) }.toMutableList()
        // The same name again is other text ("Good source of calcium"): the first with a value wins.
        rows.sortByDescending { it.values.isNotEmpty() }
        val unique = rows.distinctBy { it.nutrient }.sortedBy { it.y }
        if (unique.size < if (title != null || heading.isNotEmpty()) 2 else 5) return null

        val pitch = pitch(unique)
        val used = mutableSetOf<OcrLine>()
        val rowLines = unique.map { it.line }.toSet()
        val range = unique.first().y - 0.7 * pitch..unique.last().y + 0.7 * pitch
        val loose =
            lines.filter { it !in rowLines && level(it) in range }.mapNotNull { l ->
                valuesOnly(l)?.let { ValueLine(l, it, level(l)) }
            }
        val unplaced = place(loose, unique, pitch)
        used += loose.map { it.line }

        val out = mutableListOf<OcrLine>()
        fun say(text: String, at: OcrLine) {
            out += OcrLine(text, at.box)
        }
        (title ?: unique.first().line).let { say("Nutrition Facts", it) }
        title?.let { used += it }

        val firstRow = unique.first().y - 0.5 * pitch
        val header = lines.filter { it !in rowLines && it !in used && level(it) in top..firstRow }
        header.filter { servingsPer.containsMatchIn(it.text) }.forEach {
            say(it.text.trim(), it)
            used += it
        }
        header.firstOrNull { hasWords(it.text, "serving", "size") }?.let { l ->
            val beside = header.filter { it !in used && it !== l && it.box.left > l.box.right - l.box.height }
                .filter { abs(level(it) - level(l)) < l.box.height }
                .sortedBy { it.box.left }
            say(fixServing((listOf(l) + beside).joinToString(" ") { it.text.trim() }), l)
            used += l
            used += beside
        }
        val columnNames = columnNames(header).also { used += it.second }.first
        val calories = calories(header, used, ::level)

        val split = columnSplit(unique)
        val columns = if (split == null) 1 else 2
        var lostPercent = unplaced
        var saidLost = false
        for (c in 0 until columns) {
            if (columns ==
                2
            ) {
                say(columnNames?.get(c) ?: if (c == 0) "First column" else "Second column", unique[0].line)
            }
            fun valuesOf(row: Row) = row.values.sortedBy { it.left }
                .filter { split == null || (it.centerX < split) == (c == 0) }

            // Rows that should have a percentage. If most do, the others were lost, not left out.
            val due = unique.filter { it.nutrient.percentExpected && valuesOf(it).isNotEmpty() }
            val lost = due.filter { row -> valuesOf(row).none { it.kind == Kind.PERCENT } }.toSet()
            val mostRead = lost.size * 2 <= due.size
            if (!mostRead && (heading.isNotEmpty() || lost.size < due.size)) lostPercent = true
            if (mostRead && lost.isNotEmpty()) saidLost = true
            var explained = false
            fun sayCalories() = calories?.let { (line, numbers) ->
                val n = if (columns == 2 && numbers.size != 2) null else numbers.getOrNull(c)
                say(if (n == null) "Calories, amount not clear" else "Calories $n", line)
            }

            fun sayRow(row: Row) {
                val text = describe(row.nutrient, valuesOf(row), explain = !explained) +
                    if (mostRead && row in lost) ", percentage not clear" else ""
                explained = explained || "%" in text
                say(text, row.line)
            }
            for (name in first) {
                val row = unique.firstOrNull { it.nutrient.name == name }
                when {
                    name == "Calories" && calories != null -> sayCalories()
                    row != null -> sayRow(row)
                    else -> say("$name not found", unique[0].line)
                }
            }
            if ("Calories" !in first) sayCalories()
            unique.filter { it.nutrient.name !in first }
                .sortedBy { Nutrients.all.indexOf(it.nutrient) }
                .forEach { sayRow(it) }
        }
        if (lostPercent && !saidLost) say("Some percentages were not clear.", unique.last().line)

        used += rowLines
        used += heading
        used += header.filter { amountPer.containsMatchIn(it.text) }
        used += blocks.flatMap { footnote(it) }
        used += lines.filter { level(it) > range.endInclusive && isNoteText(it.text) }
        val rest = blocks
            .map { b -> b.copy(lines = b.lines.filter { it !in used }) }
            .filter { it.lines.isNotEmpty() }
            .map { b -> b.copy(box = boxAround(b.lines)) }
        return out.map { listOf(it) } + ReadingOrder.order(rest)
    }

    private val OcrLine.centerX get() = (box.left + box.right) / 2.0

    private fun boxAround(lines: List<OcrLine>) = Box(
        lines.minOf { it.box.left },
        lines.minOf { it.box.top },
        lines.maxOf { it.box.right },
        lines.maxOf { it.box.bottom }
    )

    private fun hasWords(text: String, vararg words: String): Boolean {
        val found = text.split(Regex("""\s+""")).map { Nutrients.canon(it) }
        return words.all { w -> found.any { Nutrients.same(it, Nutrients.canon(w)) } }
    }

    private fun isDailyValueHeading(text: String) =
        Regex("""(?i)^\W*((%|9%|96|0%)?\s*(daily\s+value|dv)\W*)+$""").containsMatchIn(text.trim())

    /** How far rows drop per pixel to the right, from the widest lines: end to end, so curves cancel out. */
    private fun slope(lines: List<OcrLine>): Double {
        val widest = lines.maxOfOrNull { it.box.width } ?: return 0.0
        val wide = lines.filter { it.box.width >= widest * 0.6 }
        return wide.sumOf { it.slope.toDouble() * it.box.width } / wide.sumOf { it.box.width }.coerceAtLeast(1)
    }

    /** The usual distance between rows. */
    private fun pitch(rows: List<Row>): Double {
        val height = rows.map { it.line.box.height }.sorted()[rows.size / 2].toDouble()
        val gaps = rows.zipWithNext { a, b -> b.y - a.y }.filter { it > height / 2 }.sorted()
        return if (gaps.isEmpty()) height * 1.4 else gaps[gaps.size / 2].coerceAtMost(height * 3)
    }

    private fun valuesIn(text: String, line: OcrLine, offset: Int = 0): List<Value> =
        value.findAll(text).mapNotNull { m ->
            val (less, digits, unit) = m.destructured
            // Letters alone ("I", "Ol") are a number only with a unit after them: "Og" is 0g.
            if (unit.isEmpty() && digits.none { it.isDigit() }) return@mapNotNull null
            val n = digits.map {
                when (it) {
                    'O', 'o' -> '0'
                    'I', 'i', 'l', '|' -> '1'
                    ',' -> '.'
                    else -> it
                }
            }.joinToString("")
            // "1,200mg": a comma before three digits groups thousands.
            val number = if (Regex("""\d+,\d{3}""").matches(digits)) digits.replace(",", "") else n
            val kind = when (unit) {
                "" -> Kind.NUMBER
                "%" -> Kind.PERCENT
                else -> Kind.AMOUNT
            }
            val clean = when (unit) {
                "mcq", "meg" -> "mcg"
                "mng", "rng", "mq" -> "mg"
                else -> unit
            }
            val perChar = line.box.width.toDouble() / line.text.length.coerceAtLeast(1)
            Value(
                kind,
                (if (less.isEmpty()) "" else "<") + number + clean,
                line.box.left + (offset + m.range.first) * perChar,
                line.box.left + (offset + m.range.last + 1) * perChar
            )
        }.toList()

    private fun hasOtherWords(text: String) = text.replace(value, " ").replace(filler, " ").any { it.isLetter() }

    /** The values in a line that holds nothing else, or null. */
    private fun valuesOnly(line: OcrLine): List<Value>? {
        if (hasOtherWords(line.text)) return null
        return valuesIn(line.text, line).takeIf { it.isNotEmpty() }
    }

    /** The nutrients named in a line, each with the values after it; none if the line says anything else. */
    private fun rowsIn(line: OcrLine, y: Double): List<Row> {
        val words = Regex("""[^\s,()•]+""").findAll(line.text).toList()
        val names = mutableListOf<Pair<Nutrient, IntRange>>()
        var i = 0
        while (i < words.size) {
            val match = Nutrients.all.flatMap { n -> n.spellings.map { n to it } }
                .filter { (_, s) ->
                    i + s.size <= words.size &&
                        s.indices.all { Nutrients.same(Nutrients.canon(words[i + it].value), s[it]) }
                }.maxByOrNull { (_, s) -> s.sumOf { it.length } }
            if (match == null) {
                i++
            } else {
                names += match.first to words[i].range.first..words[i + match.second.size - 1].range.last
                i += match.second.size
            }
        }
        if (names.isEmpty()) return emptyList()
        val others = names.foldRight(line.text) { (_, r), t -> t.replaceRange(r, " ".repeat(r.last - r.first + 1)) }
        if (hasOtherWords(others)) return emptyList()
        val perChar = line.box.width.toDouble() / line.text.length
        val rows = names.mapIndexed { k, (nutrient, r) ->
            // "Includes 10g Added Sugars" has its amount before the name.
            val start = if (k == 0) 0 else r.first
            val end = names.getOrNull(k + 1)?.second?.first ?: line.text.length
            Row(nutrient, line, line.box.left + r.first * perChar, y).apply {
                values += valuesIn(others.substring(start, end), line, start)
            }
        }
        // A run of bare names is an ingredients list: "Niacin, Iron, Riboflavin".
        return if (rows.size > 1 && rows.any { it.values.isEmpty() }) emptyList() else rows
    }

    private fun plausible(n: Nutrient, amount: Double, percent: Double): Boolean {
        val expected = amount / (n.daily ?: return false) * 100
        return abs(percent - expected) <= maxOf(3.0, expected * 0.25)
    }

    /** Gives each line of values to the row it stands beside. Returns true if any didn't fit. */
    private fun place(loose: List<ValueLine>, rows: List<Row>, pitch: Double): Boolean {
        var unplaced = false
        val width = (rows.map { it.line } + loose.map { it.line }).let { l ->
            l.maxOf { it.box.right } - l.minOf { it.box.left }
        }
        val columns = mutableListOf<MutableList<ValueLine>>()
        for (v in loose.sortedBy { it.line.centerX }) {
            val last = columns.lastOrNull()
            if (last != null && v.line.centerX - last.last().line.centerX < width * 0.06) {
                last += v
            } else {
                columns += mutableListOf(v)
            }
        }

        // The row beside a value; on a label with two sets of nutrients, the closest to its left.
        fun beside(v: ValueLine, shift: Double): Row? {
            val near = rows.filter { it.left < v.line.box.left && abs(it.y - v.y - shift) < pitch / 2 }
            val from = near.maxOfOrNull { it.left } ?: return null
            return near.filter { it.left > from - width * 0.15 }.minByOrNull { abs(it.y - v.y - shift) }
        }

        fun fit(column: List<ValueLine>, shift: Double): Double {
            var score = -abs(shift) / pitch * column.size * 0.3
            for (v in column) {
                val row = beside(v, shift) ?: continue
                score += 1 - abs(row.y - v.y - shift) / (pitch / 2)
                val percent = v.values.singleOrNull()?.takeIf { it.kind == Kind.PERCENT } ?: continue
                val amount = row.values.firstOrNull { it.kind == Kind.AMOUNT }
                if (row.nutrient.daily == null) {
                    score -= 1
                } else if (amount != null) {
                    score += if (plausible(row.nutrient, amount.number, percent.number)) 0.5 else -0.5
                }
            }
            return score
        }

        val found = mutableListOf<Pair<Row, ValueLine>>()
        for (column in columns) {
            val shift = if (column.size < 3) 0.0 else (-10..10).map { it * pitch / 20 }.maxBy { fit(column, it) }
            val taken = mutableMapOf<Row, MutableList<Box>>()
            for (v in column.sortedBy { v -> beside(v, shift)?.let { abs(it.y - v.y - shift) } ?: pitch }) {
                val row = beside(v, shift)
                val others = row?.let { taken.getOrPut(it) { mutableListOf() } }
                val box = v.line.box
                // "5g" and "6%" can be separate pieces of one row, but not one above the other.
                if (row == null || others!!.any { overlap(it, box) > minOf(it.width, box.width) / 2 }) {
                    unplaced = true
                } else {
                    others += box
                    found += row to v
                }
            }
        }
        for ((row, v) in found) row.values += v.values
        return unplaced
    }

    private fun overlap(a: Box, b: Box) = minOf(a.right, b.right) - maxOf(a.left, b.left)

    /** Where the second column starts, on "per serving / per container" labels; null if one column. */
    private fun columnSplit(rows: List<Row>): Double? {
        val splits = rows.mapNotNull { row ->
            val v = row.values.sortedBy { it.left }
            val second = v.indices.filter { v[it].kind == Kind.AMOUNT }.getOrNull(1) ?: return@mapNotNull null
            (v[second - 1].right + v[second].left) / 2
        }.sorted()
        return if (splits.size >= 3) splits[splits.size / 2] else null
    }

    private fun describe(n: Nutrient, values: List<Value>, explain: Boolean): String {
        val amount = values.firstOrNull { it.kind == Kind.AMOUNT } ?: values.firstOrNull { it.kind == Kind.NUMBER }
        // "7g" is often seen as "79". Amounts always have a unit, so a bare final 9 is the g.
        val digits = amount?.text.orEmpty()
        val amountText = when {
            amount?.kind == Kind.NUMBER && n.unit == "g" && digits.length > 1 && digits.endsWith('9') ->
                digits.dropLast(1) + "g"

            else -> amount?.text
        }
        val percent = values.firstOrNull { it.kind == Kind.PERCENT }?.let { p ->
            // "13%" is often seen as "139%": the first ring of the % sign looks like a 9.
            val shorter = p.text.removeSuffix("%").dropLast(1)
            val grams = amountText?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull()
            val wrong = p.text.endsWith("9%") && shorter.isNotEmpty() && grams != null && n.daily != null &&
                !plausible(n, grams, p.number) && plausible(n, grams, shorter.toDoubleOrNull() ?: 0.0)
            if (wrong) "$shorter%" else p.text
        }
        val name = when {
            n.name == Nutrients.ADDED_SUGARS && amountText != null -> "Includes $amountText Added Sugars"
            amountText != null -> "${n.name} $amountText"
            percent != null -> n.name
            else -> "${n.name}, amount not clear"
        }
        if (percent == null) return name
        val amountRead = amountText?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull()
        val doubt = if (amountRead != null && contradicts(n, amountRead, percent)) ", please check" else ""
        return "$name, $percent" + (if (explain) " of daily value" else "") + doubt
    }

    /**
     * The amount and percentage can't both be right, so one was misread ("200mg, 2%" for 20mg).
     * Wide limits: labels from before 2020, and from other countries, use other daily values.
     */
    private fun contradicts(n: Nutrient, amount: Double, percent: String): Boolean {
        val printed = percent.removeSuffix("%").toDoubleOrNull() ?: return false
        val expected = amount / (n.daily ?: return false) * 100
        return abs(printed - expected) > 8 && (printed > expected * 2.5 || expected > printed * 2.5)
    }

    /** "213 cup" is 2/3 cup with the slash read as a 1; "(559)" is (55g). */
    private fun fixServing(text: String) = text
        .replace(Regex("""(?<![\d/])(?:([123])[1Il|]([2348]))(?=\s*(?:cups?|tsp|tbsp)\b)""")) { m ->
            val fraction = "${m.groupValues[1]}/${m.groupValues[2]}"
            if (fraction in setOf("1/2", "1/3", "2/3", "1/4", "3/4", "1/8")) fraction else m.value
        }.replace(Regex("""\((\d+)9\)"""), "($1g)")

    private val noteWords =
        (
            "the % daily value dv tells you how much a nutrient in a serving of food contributes to a daily diet " +
                "2,000 calories a day is used for general nutrition advice"
            ).split(' ').map { Nutrients.canon(it) }.toSet()

    /** A stray piece of the standard note, when OCR splits it into several blocks. */
    private fun isNoteText(text: String): Boolean {
        val words = text.split(Regex("""[\s()]+""")).map { Nutrients.canon(it) }.filter { it.isNotEmpty() }
        return words.isNotEmpty() && words.count { w -> noteWords.any { Nutrients.same(w, it) } } >= words.size * 0.8
    }

    /** "Per serving" and "Per container" (or whatever the headings say), and their lines. */
    private fun columnNames(header: List<OcrLine>): Pair<List<String>?, List<OcrLine>> {
        val heading =
            Regex("""(?i)\b(?:per|as)\s+(?:serving|container|package|prepared|packaged|unit|bar|bottle|can)\b""")
        val found = header
            .filterNot { servingsPer.containsMatchIn(it.text) || amountPer.containsMatchIn(it.text) }
            .flatMap { l -> heading.findAll(l.text).map { Triple(it.value, l.box.left + it.range.first, l) } }
            .sortedBy { it.second }
        val names = found.map { f -> f.first.lowercase().replaceFirstChar { it.uppercase() } }
        return names.takeIf { it.size == 2 } to found.map { it.third }
    }

    /** The Calories line and its number, or two numbers on a two-column label. */
    private fun calories(
        header: List<OcrLine>,
        used: MutableSet<OcrLine>,
        level: (OcrLine) -> Double
    ): Pair<OcrLine, List<String>>? {
        val line = header.firstOrNull { l ->
            val words = l.text.trim().split(Regex("""\s+"""))
            Nutrients.same(Nutrients.canon(words[0]), Nutrients.canon("Calories")) && "from" !in l.text.lowercase()
        } ?: return null
        used += line
        val digits = Regex("""\d[\dOo]*""")
        val own = digits.findAll(line.text).map { it.value }.toList()
        val beside = header
            .filter { it !in used && it.box.left > line.box.right - line.box.height }
            .filter { abs(level(it) - level(line)) < line.box.height && Regex("""[\dOo\s]+""").matches(it.text) }
            .sortedBy { it.box.left }
        used += beside
        val numbers = own + beside.flatMap { b -> digits.findAll(b.text).map { it.value } }
        return line to numbers.map { it.replace(Regex("[Oo]"), "0") }
    }

    /** The standard "2,000 calories a day" note: the same on every label, so it is not read. */
    private fun footnote(block: OcrBlock): List<OcrLine> {
        val text = block.lines.joinToString(" ") { it.text }.lowercase()
        if ("daily value" !in text || ("calorie" !in text && "diet" !in text)) return emptyList()
        return block.lines
            .dropWhile { "daily value" !in it.text.lowercase() }
            .takeWhile { !ingredients.containsMatchIn(it.text) }
    }
}
