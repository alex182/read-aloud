package dev.readaloud.ocr

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * A "best by", "use by" or "sell by" date on a package. Only dates with such words next to them
 * count: a bare date may be when it was made. Plain Kotlin.
 */
data class ExpiryDate(
    val kind: Kind,
    /** As printed. */
    val printed: String,
    /** The last day it covers, or null if it can't be told what date is meant. */
    val date: LocalDate?,
    val monthOnly: Boolean = false,
    /** Could be read another way: 03/04/27 is March 4 in the US and 3 April elsewhere. */
    val probably: Boolean = false
) {
    enum class Kind(val words: String, internal val pattern: Regex) {
        SELL("Sell by", Regex("""\bSELL\s*BY\b""")),
        BEST("Best by", Regex("""\b(BEST\s*(IF\s*USED\s*)?(BY|BEFORE)(\s*END)?|BETTER\s*BY|ENJOY\s*BY|BBE?)\b""")),
        USE("Use by", Regex("""\b(USE\s*(BY|BEFORE)|EXP(IRY|IRES|IRATION)?(\s*DATE)?|DISCARD\s*(AFTER|BY))\b"""))
    }

    /** "Best by March 3, 2027. That is in 10 weeks." */
    fun spoken(today: LocalDate): String {
        val d = date ?: return "${kind.words} $printed. I am not sure what date that is."
        val name = d.format(DateTimeFormatter.ofPattern(if (monthOnly) "MMMM yyyy" else "MMMM d, yyyy", Locale.US))
        val said = if (probably) "$printed, probably $name" else name
        return "${kind.words} $said. ${distance(today, d)}"
    }

    private fun distance(today: LocalDate, d: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, d)
        return when {
            days == 0L -> "That is today."
            days == 1L -> "That is tomorrow."
            days > 0 -> "That is in ${span(today, d)}."
            kind == Kind.USE -> "Expired ${span(d, today)} ago."
            else -> "That was ${span(d, today)} ago."
        }
    }

    private fun span(from: LocalDate, to: LocalDate): String {
        val days = ChronoUnit.DAYS.between(from, to)
        val months = ChronoUnit.MONTHS.between(from, to)
        val (n, unit) = when {
            days < 14 -> days to "day"
            days < 60 -> days / 7 to "week"
            months < 24 -> months to "month"
            else -> months / 12 to "year"
        }
        return if (n == 1L) "1 $unit" else "$n ${unit}s"
    }

    companion object {
        private val made = Regex("""\b(MFG|MFD|MADE|PROD|PRODUCED|PACKED|PKD|PACK DATE|LOT)\b""")
        private const val MIN_CONFIDENCE = 0.6f

        /** The first expiry date in [lines]. */
        fun find(lines: List<OcrLine>, today: LocalDate): ExpiryDate? {
            for (l in lines) {
                if (unclear(l)) continue
                val text = tidy(l.text)
                // The words that come first, if there are several.
                val (kind, words) =
                    Kind.entries.mapNotNull { k -> k.pattern.find(text)?.let { k to it } }
                        .minByOrNull { it.second.range.first } ?: continue
                val rest = text.substring(words.range.last + 1).let {
                    it.take(made.find(it)?.range?.first ?: it.length)
                }
                parse(kind, rest, today)?.let { return it }
                // Often printed apart from the words: beside them, or underneath.
                lines.filter { it !== l && !unclear(it) && near(l.box, it.box) }
                    .sortedBy { kotlin.math.abs(it.box.centerY - l.box.centerY) }
                    .map { tidy(it.text) }
                    .filter { t -> !made.containsMatchIn(t) && Kind.entries.none { it.pattern.containsMatchIn(t) } }
                    .firstNotNullOfOrNull { parse(kind, it, today) }
                    ?.let { return it }
            }
            return null
        }

        private fun unclear(l: OcrLine) = (l.confidence ?: 1f) < MIN_CONFIDENCE

        private fun near(words: Box, date: Box): Boolean {
            val height = maxOf(words.height, date.height)
            val beside = words.verticalOverlap(date) > minOf(words.height, date.height) / 2 &&
                date.left - words.right in -height..4 * height
            val across = minOf(words.right, date.right) - maxOf(words.left, date.left)
            return beside || (across > 0 && date.top - words.bottom in -height / 2..height * 3 / 2)
        }

        /** Letters that are often read for digits, where only a digit makes sense. */
        private fun tidy(text: String) = text.uppercase()
            .replace(Regex("""(?<=\d)O|O(?=\d)"""), "0")
            .replace(Regex("""(?<=\d)[IL|](?=\d)"""), "1")

        private const val SEP = """[ .,/\-]"""
        private const val MONTH = """(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*"""

        /** Not cut out of a longer number or a time. */
        private const val END = """(?![\d:])"""
        private const val START = """(?<!\d)"""
        private val yearMonthDay = Regex("""$START(20\d\d)$SEP(\d{1,2})$SEP(\d{1,2})$END""")
        private val yearNameDay = Regex("""$START(20\d\d)$SEP*$MONTH$SEP*(\d{1,2})$END""")
        private val dayNameYear = Regex("""$START(\d{1,2})$SEP*$MONTH$SEP*(20\d\d|\d\d)$END""")

        // Not after a number: "45 MAR 2027" is a misread day, not a month.
        private val nameYear = Regex("""(?<!\d)(?<!\d$SEP)\b$MONTH$SEP*(20\d\d)$END""")
        private val nameDayYear = Regex("""\b$MONTH$SEP*(\d{1,2})$SEP+(20\d\d|\d\d)$END""")
        private val nameDayYearClose = Regex("""(?<!\d)(?<!\d$SEP)\b$MONTH$SEP*(\d\d)(20\d\d|\d\d)$END""")
        private val namePlusNumber = Regex("""\b$MONTH$SEP*(\d{1,2})$END""")
        private val threeNumbers = Regex("""$START(\d{1,2})$SEP(\d{1,2})$SEP(20\d\d|\d\d)$END""")
        private val monthYear = Regex("""$START(\d{1,2})$SEP(20\d\d)$END""")
        private val twoNumbers = Regex("""$START(\d{1,2})[/.\-](\d\d)$END""")
        private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

        internal fun parse(kind: Kind, text: String, today: LocalDate): ExpiryDate? {
            fun month(name: String) = months.indexOf(name) + 1

            fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }

            fun day(m: MatchResult, y: String, month: Int, d: String, probably: Boolean = false): ExpiryDate? {
                val date =
                    try {
                        LocalDate.of(year(y), month, d.toInt())
                    } catch (_: DateTimeException) {
                        return null
                    }
                return ExpiryDate(kind, m.value.trim(), date, probably = probably).takeIf { sensible(date, today) }
            }

            fun wholeMonth(m: MatchResult, y: String, month: Int, probably: Boolean = false): ExpiryDate? {
                if (month !in 1..12) return null
                val end = YearMonth.of(year(y), month).atEndOfMonth()
                return ExpiryDate(kind, m.value.trim(), end, monthOnly = true, probably = probably)
                    .takeIf { sensible(end, today) }
            }

            fun <T> Regex.on(use: (MatchResult, List<String>) -> T?): T? =
                find(text)?.let { use(it, it.groupValues.drop(1)) }

            return yearMonthDay.on { m, (y, mo, d) -> day(m, y, mo.toInt(), d) }
                ?: yearNameDay.on { m, (y, mo, d) -> day(m, y, month(mo), d) }
                ?: dayNameYear.on { m, (d, mo, y) -> day(m, y, month(mo), d) }
                ?: nameYear.on { m, (mo, y) -> wholeMonth(m, y, month(mo)) }
                ?: nameDayYear.on { m, (mo, d, y) -> day(m, y, month(mo), d) }
                ?: nameDayYearClose.on { m, (mo, d, y) -> day(m, y, month(mo), d) }
                ?: threeNumbers.on { m, (a, b, y) ->
                    // The US order, unless it can't be.
                    if (a.toInt() > 12) {
                        day(m, y, b.toInt(), a)
                    } else {
                        day(m, y, a.toInt(), b, probably = b.toInt() <= 12 && a.toInt() != b.toInt())
                    }
                }
                ?: monthYear.on { m, (mo, y) -> wholeMonth(m, y, mo.toInt()) }
                ?: twoNumbers.on { m, (a, b) ->
                    // "EXP 08/27" on medicine is a month and year; on food it may be a day.
                    (if (kind == Kind.USE) wholeMonth(m, b, a.toInt(), probably = true) else null)
                        ?: ExpiryDate(kind, m.value.trim(), null).takeIf { a.toInt() in 1..12 }
                }
                // "MAR 27": the 27th, or 2027?
                ?: namePlusNumber.on { m, _ -> ExpiryDate(kind, m.value.trim(), null) }
        }

        /** A date many years away is a misreading. */
        private fun sensible(d: LocalDate, today: LocalDate) = d > today.minusYears(10) && d < today.plusYears(10)
    }
}
