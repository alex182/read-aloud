package dev.readaloud.ui.reader

import android.util.Log
import dev.readaloud.BuildConfig
import dev.readaloud.speech.SentenceSplitter
import dev.readaloud.speech.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Something the camera screen notices by itself, like a barcode: said once [agree] frames show the
 * same thing, and not again until it has been out of view for [memoryMillis].
 *
 * Everything runs on [scope]'s thread, which must be the one calling [onFrame].
 */
abstract class Spotting(
    protected val speaker: Speaker,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val memoryMillis: Long,
    private val agree: Int
) {
    protected val shown = MutableStateFlow("")

    /** What was said last, for the screen; "" once the thing is gone. */
    val text: StateFlow<String> = shown.asStateFlow()
    private var candidate: String? = null
    private var candidateSeen = 0L
    private var hits = 0
    private var current: String? = null
    private var lastSeen = 0L
    private var job: Job? = null
    private var sentences = emptyList<String>()
    private var sayUntil = 0L

    /** What to say about [thing]; may take a while. */
    protected abstract suspend fun describe(thing: String): String

    /** For the log line that scripts/e2e.sh checks. */
    protected abstract val logName: String

    /** Something is being said, or shown for long enough to read with the voice off. */
    val saying: Boolean
        get() {
            if (clock() < sayUntil) return true
            val s = speaker.state.value
            return speaker.enabled && s.speaking && sentences.isNotEmpty() && s.sentences == sentences
        }

    /** Something is being looked up or said: nothing else should take over. */
    val busy: Boolean get() = job?.isActive == true || saying

    /** [things] are in view now. */
    fun onFrame(things: List<String>) {
        val now = clock()
        if (current != null && current in things) {
            lastSeen = now
            return
        }
        if (current != null && now - lastSeen > memoryMillis && !busy) {
            current = null
            shown.value = ""
        }
        val thing = things.firstOrNull() ?: return
        hits = if (thing == candidate && now - candidateSeen <= AGREE_WITHIN) hits + 1 else 1
        candidate = thing
        candidateSeen = now
        if (hits >= agree) start(thing, now)
    }

    private fun start(thing: String, now: Long) {
        job?.cancel()
        candidate = null
        current = thing
        lastSeen = now
        job = scope.launch { say(describe(thing)) }
    }

    private fun say(message: String) {
        // Debug builds only: what the user points the camera at stays private.
        if (BuildConfig.DEBUG) Log.i(TAG, "$logName: $message")
        shown.value = message
        sentences = SentenceSplitter.split(message)
        sayUntil = clock() + if (speaker.enabled) START_MILLIS else 1_500L + 50L * message.length
        speaker.speak(message)
    }

    /** Something else is on the screen now. */
    fun clearText() {
        shown.value = ""
    }

    /** Stops: the camera is being used for something else, or this was turned off. */
    fun cancel() {
        // Not said yet: do it again if it is still there afterwards.
        if (job?.isActive == true) current = null
        job?.cancel()
        candidate = null
        sayUntil = 0
        shown.value = ""
    }

    companion object {
        const val TAG = "ReadAloud.Barcode"
        private const val AGREE_WITHIN = 1_200L

        /** Time for the speaker to report that it is speaking. */
        private const val START_MILLIS = 500L
    }
}
