package dev.readaloud.ocr

/** What to tell someone aiming the camera at text. */
enum class Advice(val spoken: String) {
    NO_TEXT("No text"),
    MOVE_CLOSER("Move closer"),
    MOVE_AWAY("Move further away"),
    MOVE_UP("Move up"),
    MOVE_DOWN("Move down"),
    MOVE_LEFT("Move left"),
    MOVE_RIGHT("Move right"),
    GOOD("Good. Hold still and tap to read")
}

/**
 * Looks at where text was found in a preview frame (upright pixel coordinates) and says how to
 * move the phone. The phone is held over the page in portrait: text cut off at the top of the
 * frame means there is more text further up the page, so "Move up".
 */
object AimingAdvisor {
    /** Lines whose height is under this share of the frame are too small to read well. */
    const val MIN_LINE_HEIGHT = 0.018f

    /** A box within this share of the frame from an edge counts as cut off by it. */
    const val EDGE = 0.02f

    fun advise(width: Int, height: Int, lines: List<Box>): Advice {
        if (lines.isEmpty()) return Advice.NO_TEXT
        val ex = (width * EDGE).toInt()
        val ey = (height * EDGE).toInt()
        val top = lines.any { it.top <= ey }
        val bottom = lines.any { it.bottom >= height - ey }
        val left = lines.any { it.left <= ex }
        val right = lines.any { it.right >= width - ex }
        val heights = lines.map { it.height }.sorted()
        val median = heights[heights.size / 2]
        return when {
            (left && right) || (top && bottom) ->
                if (median <
                    height * MIN_LINE_HEIGHT * 3
                ) {
                    Advice.GOOD
                } else {
                    Advice.MOVE_AWAY
                }

            median < height * MIN_LINE_HEIGHT -> Advice.MOVE_CLOSER

            top -> Advice.MOVE_UP

            bottom -> Advice.MOVE_DOWN

            left -> Advice.MOVE_LEFT

            right -> Advice.MOVE_RIGHT

            else -> Advice.GOOD
        }
    }

    /** Share of the frame covered by text, 0..1 (for the aiming beep's pitch). */
    fun coverage(width: Int, height: Int, lines: List<Box>): Float =
        (lines.sumOf { it.width.toLong() * it.height } / (width.toFloat() * height)).coerceIn(0f, 1f)
}

/**
 * Decides when aiming advice is spoken, so it helps without chattering:
 * - advice must be the same on two frames in a row before it's said;
 * - it's said when it changes, and repeated at most every [repeatMillis] ("No text" more rarely);
 * - nothing is said while the app is saying something else;
 * - [Advice.GOOD] held steady for [steadyMillis] makes [onSteady] fire once (auto-capture).
 */
class AimingCoach(
    private val speak: (String) -> Unit,
    private val isSpeaking: () -> Boolean,
    private val onSteady: () -> Unit = {},
    private val repeatMillis: Long = 4_000,
    private val noTextRepeatMillis: Long = 8_000,
    private val steadyMillis: Long = 1_500
) {
    private var candidate: Advice? = null
    private var stable: Advice? = null
    private var spoken: Advice? = null
    private var spokenAt = Long.MIN_VALUE / 2
    private var goodSince: Long? = null
    private var steadyFired = false

    fun onFrame(advice: Advice, now: Long) {
        if (advice != candidate) {
            candidate = advice
            return
        }
        if (advice != stable) {
            stable = advice
            goodSince = if (advice == Advice.GOOD) now else null
            steadyFired = false
        }
        val good = goodSince
        if (good != null && !steadyFired && now - good >= steadyMillis) {
            steadyFired = true
            onSteady()
        }
        if (isSpeaking()) return
        val wait = if (advice == Advice.NO_TEXT) noTextRepeatMillis else repeatMillis
        if (advice != spoken || now - spokenAt >= wait) {
            // "Good" is said once per steady stretch; repeating it is just noise.
            if (advice == Advice.GOOD && spoken == Advice.GOOD) return
            spoken = advice
            spokenAt = now
            speak(advice.spoken)
        }
    }

    fun reset() {
        candidate = null
        stable = null
        spoken = null
        goodSince = null
        steadyFired = false
    }
}
