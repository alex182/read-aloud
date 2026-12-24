package dev.readaloud.ocr

import java.util.IdentityHashMap

/**
 * Live reading: decides what to say from a stream of camera frames, so that text is read once as
 * the camera finds it, without chattering.
 *
 * - A line counts once two frames agree on it, which drops misreadings from a moving camera.
 * - A line already read isn't read again until it has been out of view for [memoryMillis].
 * - Text is read a few lines at a time, from what is in view at that moment.
 * - Pointing at something else drops what is being said, once it has been out of view for
 *   [leaveMillis] and there is something new to say. With nothing new, it is finished.
 * - Text cut off by the edge of the frame is left out, and so is text that is too small or too
 *   unclear to trust.
 * - A line is never skipped inside a paragraph or table row, which could change what it says: the
 *   reader waits for it to become clear, and after [settleMillis] reads it as well as it can, if
 *   at least half of the paragraph is clear.
 * - A nutrition label is named, with the advice to take a picture, not read.
 *
 * Plain Kotlin, called from one thread; times are in milliseconds.
 */
class LiveReader(
    private val voice: Voice,
    private val memoryMillis: Long = 8_000,
    private val leaveMillis: Long = 1_500,
    private val settleMillis: Long = 1_500
) {
    interface Voice {
        /** Something is being said, by this reader or anything else in the app. */
        val busy: Boolean

        /** What is being said is the last text given to [say]. */
        val mine: Boolean

        /** Says [text], dropping anything being said. */
        fun say(text: String)
    }

    private class Track(var key: Key, var box: Box, var since: Long) {
        var lastSeen = since

        /** Clear sightings. */
        var hits = 0
        var spoken = false
        val confirmed get() = hits >= 2
        val ready get() = confirmed && !spoken
    }

    private class Key(text: String) {
        val words = WORD.findAll(text.lowercase()).map { alike(it.value) }.toList()
        val joined = words.joinToString(" ")

        /** Parts where one wrong character changes the meaning: "Room 12", "Platform B". */
        val exact = words.filter { w -> w.length == 1 || w.any(Char::isDigit) }

        /** Characters that are often confused become the same one: "p1ease", "Refills: O". Only for comparing. */
        private fun alike(word: String) = when (word) {
            "o" -> "0"
            "l", "i" -> "1"
            else -> word.replace(ONE, "l").replace(ZERO, "o")
        }
    }

    private val tracks = mutableListOf<Track>()
    private var batch = emptyList<Track>()
    private var labelSeen = Long.MIN_VALUE / 2

    /** Whether a line that could be read was in view in the last [millis]. */
    fun hasText(now: Long, millis: Long = 1_000): Boolean = tracks.any { it.confirmed && now - it.lastSeen <= millis }

    /** Several lines in view at [now] are too small or unclear to read, and everything else has been read. */
    fun leftOut(now: Long): Boolean =
        tracks.none { it.ready } && tracks.count { it.lastSeen == now && !it.spoken && it.hits == 0 } >= 2

    fun onFrame(width: Int, height: Int, blocks: List<OcrBlock>, now: Long) {
        val label = nutritionLabel(blocks)
        if (label != null) labelSeen = now
        // Still the same label, with its title missed in this frame.
        if (label == null && now - labelSeen <= AGREE_WITHIN) return
        read(width, height, label ?: blocks, now)
    }

    /**
     * A nutrition label in view is named, not read: small numbers are too often wrong in a camera
     * frame, and a full picture puts amounts and names together.
     */
    private fun nutritionLabel(blocks: List<OcrBlock>): List<OcrBlock>? {
        val title =
            blocks.flatMap { it.lines }.firstOrNull { similarity(Key(it.text).joined, "nutrition facts") >= SAME }
                ?: return null
        return listOf(OcrBlock(listOf(title.copy(text = NUTRITION_LABEL)), title.box))
    }

    private fun read(width: Int, height: Int, blocks: List<OcrBlock>, now: Long) {
        tracks.removeAll { now - it.lastSeen > memoryMillis }
        val whole =
            FrameText
                .tidy(ReadingOrder.clean(blocks), width)
                .filter { b -> b.lines.none { cutOffAtSide(it.box, width) } }
                .map { b -> b.copy(lines = b.lines.filter { !cutOffAtEnd(it.box, height) }) }
                .filter { it.lines.isNotEmpty() }
        val seen = match(whole.flatMap { it.lines }, now)
        val ready = seen.values.filter { it.ready }
        if (ready.isEmpty()) return
        val late = ready.any { now - it.since >= settleMillis }
        // Wait until most of what is in view is certain, so reading starts at the top, and for a
        // frame that has every line: text recognition sometimes misses one.
        val readable = seen.values.filter { it.hits > 0 }
        val settled = readable.count { it.confirmed } >= readable.size * SETTLED_SHARE
        val missing = tracks.any { it.ready && it.lastSeen < now && now - it.lastSeen <= AGREE_WITHIN }
        if (!late && (!settled || missing)) return
        val news =
            whole
                .map { b -> b.copy(lines = b.lines.filter { l -> seen[l]?.spoken == false }) }
                .filter { it.lines.isNotEmpty() }
        val next = complete(ReadingOrder.order(news), seen, late)
        if (next.isEmpty()) return
        if (voice.busy) {
            val left = voice.mine && batch.isNotEmpty() && batch.all { now - it.lastSeen > leaveMillis }
            if (!left) return
            // Cut off, so not heard: read it again if the camera comes back to it.
            takeBack()
        }
        say(next, seen)
    }

    /** What was being said was cut off by something else the app said: read it again. */
    fun takeBack() {
        batch.forEach { it.spoken = false }
        batch = emptyList()
    }

    /** Treats everything in view as read: stay quiet until there is something new. */
    fun hush() {
        tracks.forEach {
            it.spoken = true
            it.hits = maxOf(it.hits, 2)
        }
        batch = emptyList()
    }

    /** Forgets what has been read. */
    fun reset() {
        tracks.clear()
        labelSeen = Long.MIN_VALUE / 2
        batch = emptyList()
    }

    /** Words are missing from the line, so its whole paragraph is left out. */
    private fun cutOffAtSide(b: Box, width: Int) = (width * AimingAdvisor.EDGE).toInt().let {
        b.left <= it || b.right >= width - it
    }

    /** The top or bottom line of the frame: the lines next to it are still whole. */
    private fun cutOffAtEnd(b: Box, height: Int) = (height * AimingAdvisor.EDGE).toInt().let {
        b.top <= it || b.bottom >= height - it
    }

    private fun clear(l: OcrLine): Boolean {
        val confidence = l.confidence ?: 1f
        if (l.box.height < MIN_HEIGHT || confidence < MIN_CONFIDENCE) return false
        val letters = l.text.count(Char::isLetterOrDigit)
        val marks = l.text.count { !it.isWhitespace() } - letters
        // A lone character is often a speck or a corner, but it can be a bus number.
        return letters > marks && (letters > 1 || confidence >= SURE)
    }

    /** Pairs the lines of this frame with those seen before; the rest are new. */
    private fun match(lines: List<OcrLine>, now: Long): Map<OcrLine, Track> {
        val found = IdentityHashMap<OcrLine, Track>()
        val free = tracks.toMutableList()
        for (l in lines) {
            val key = Key(l.text)
            if (key.words.isEmpty()) continue
            val t =
                free
                    .filter { same(it, key, l.box, now) }
                    .maxByOrNull { similarity(it.key.joined, key.joined) + if (here(it, l.box, now)) 1f else 0f }
            if (t == null) {
                val whole = tracks.firstOrNull { it.spoken && isPartOf(key, l.box, it, now) }
                if (whole != null) {
                    whole.lastSeen = now
                } else {
                    found[l] =
                        Track(key, l.box, now).also {
                            if (clear(l)) it.hits = 1
                            tracks += it
                        }
                }
                continue
            }
            free -= t
            if (!t.confirmed && now - t.lastSeen > AGREE_WITHIN) {
                t.hits = 0
                t.since = now
            }
            if (clear(l)) t.hits++
            t.lastSeen = now
            t.box = l.box
            // Once read, keep the wording that was read.
            if (!t.spoken) t.key = key
            found[l] = t
        }
        return found
    }

    private fun same(t: Track, key: Key, box: Box, now: Long): Boolean {
        if (t.key.joined == key.joined) return true
        if (t.key.exact != key.exact) return false
        val alike = similarity(t.key.joined, key.joined)
        // In the same place a line may wobble more, once it has been read.
        if (here(t, box, now)) return alike >= if (t.spoken) SAME_PLACE else SAME
        return t.key.words.size == key.words.size && alike >= SAME
    }

    /** Seen in about this place a moment ago. */
    private fun here(t: Track, box: Box, now: Long): Boolean {
        if (now - t.lastSeen > AGREE_WITHIN) return false
        val w = minOf(t.box.right, box.right) - maxOf(t.box.left, box.left)
        val h = t.box.verticalOverlap(box)
        return w > minOf(t.box.width, box.width) / 2 && h > minOf(t.box.height, box.height) / 2
    }

    /** A piece of a line that was read whole: text recognition sometimes splits lines. */
    private fun isPartOf(key: Key, box: Box, whole: Track, now: Long): Boolean {
        if (key.words.size >= whole.key.words.size) return false
        if (key.words.size < 2 && !here(whole, box, now)) return false
        return whole.key.words.windowed(key.words.size).any { it == key.words }
    }

    /** The lines of the frame that went into [p]. A table row is one new line covering its cells. */
    private fun members(p: List<OcrLine>, seen: Map<OcrLine, Track>): List<Track> = p.flatMap { l ->
        seen[l]?.let(::listOf) ?: seen.filterKeys { covers(l.box, it.box) }.values.filter { !it.spoken }
    }

    /**
     * The paragraphs that can be read now. One with nothing certain in it is left out; one that is
     * partly certain holds up those after it, until it is [late]. Then it needs to be half certain.
     */
    private fun complete(
        paragraphs: List<List<OcrLine>>,
        seen: Map<OcrLine, Track>,
        late: Boolean
    ): List<List<OcrLine>> {
        val out = mutableListOf<List<OcrLine>>()
        for (p in paragraphs) {
            val tracks = members(p, seen)
            val clear = tracks.count { it.confirmed }
            // Seen clearly once: it keeps its place for now.
            val hopeful = !late && tracks.any { it.hits > 0 }
            if (!hopeful && (clear == 0 || clear * 2 < tracks.size)) continue
            if (!late && clear < tracks.size) break
            out += p
        }
        return out
    }

    private fun say(paragraphs: List<List<OcrLine>>, seen: Map<OcrLine, Track>) {
        val taken = take(paragraphs)
        batch = members(taken.flatten(), seen)
        batch.forEach { it.spoken = true }
        voice.say(ReadingOrder.toText(taken))
    }

    private fun covers(row: Box, cell: Box) = cell.left >= row.left &&
        cell.right <= row.right &&
        cell.top >= row.top &&
        cell.bottom <= row.bottom

    /** The first lines, up to the end of a sentence or paragraph after about [CHUNK] characters. */
    private fun take(paragraphs: List<List<OcrLine>>): List<List<OcrLine>> {
        val out = mutableListOf<List<OcrLine>>()
        var length = 0
        for (p in paragraphs) {
            val lines = mutableListOf<OcrLine>()
            out += lines
            for (l in p) {
                lines += l
                length += l.text.length
                val ends = l.text.trimEnd().lastOrNull()?.let { it in ".!?" } == true
                if (length >= CHUNK && (ends || length >= 2 * CHUNK)) return out
            }
            if (length >= CHUNK) return out
        }
        return out
    }

    companion object {
        const val NUTRITION_LABEL = "Nutrition label. Tap to read it."
        private val WORD = Regex("""[\p{L}\p{N}]+""")
        private val ONE = Regex("""1(?=\p{L})""")
        private val ZERO = Regex("""0(?=\p{L})""")

        /** Two readings this alike are the same line, misread a little. */
        private const val SAME = 0.8f
        private const val SAME_PLACE = 0.5f
        private const val AGREE_WITHIN = 1_200L
        private const val SETTLED_SHARE = 0.6f
        private const val MIN_CONFIDENCE = 0.5f
        private const val SURE = 0.8f

        /** Pixels, for the height of a line. Below this ML Kit guesses at letters. */
        private const val MIN_HEIGHT = 14
        private const val CHUNK = 200

        /** 1 for equal texts, 0 for nothing in common (edit distance over the longer length). */
        internal fun similarity(a: String, b: String): Float {
            val longest = maxOf(a.length, b.length)
            if (longest == 0) return 1f
            var row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val next = IntArray(b.length + 1)
                next[0] = i
                for (j in 1..b.length) {
                    val change = row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                    next[j] = minOf(change, row[j] + 1, next[j - 1] + 1)
                }
                row = next
            }
            return 1f - row[b.length].toFloat() / longest
        }
    }
}
