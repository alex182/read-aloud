package dev.readaloud.ui.reader

import android.util.Log
import dev.readaloud.BuildConfig
import dev.readaloud.controls.PlaybackControls
import dev.readaloud.ocr.LiveReader
import dev.readaloud.ocr.OcrBlock
import dev.readaloud.speech.SentenceSplitter
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live reading on the camera screen: gives [LiveReader] the app's voice, keeps the text being
 * read for the screen, and lets the volume keys and headset quiet or repeat it.
 *
 * [onFrame] and [onSpeech] must be called on the same thread.
 */
class LiveReading(private val speaker: Speaker, private val clock: () -> Long) : PlaybackControls {
    private val _text = MutableStateFlow("")

    /** What was read last, for the screen. */
    val text: StateFlow<String> = _text.asStateFlow()
    private var sentences = emptyList<String>()
    private var heard = false
    private var sayUntil = 0L
    private var stuckSince: Long? = null

    private val reader =
        LiveReader(
            object : LiveReader.Voice {
                override val busy: Boolean
                    get() {
                        if (clock() < sayUntil) return true
                        val s = speaker.state.value
                        // Until the voice has loaded, text waits its turn without "speaking".
                        return speaker.enabled && (s.speaking || (!s.ready && s.error == null))
                    }
                override val mine: Boolean get() = if (speaker.enabled) isMine(speaker.state.value) else true

                override fun say(text: String) = this@LiveReading.say(text)
            }
        )

    private fun isMine(s: SpeechState) = sentences.isNotEmpty() && s.sentences == sentences

    private fun say(text: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, "live: " + text.replace(Regex("\\s+"), " "))
        _text.value = text
        sentences = SentenceSplitter.split(text)
        heard = false
        // With the voice off, leave the text on screen long enough to read.
        sayUntil = clock() + if (speaker.enabled) START_MILLIS else 1_500L + 50L * text.length
        speaker.speak(text)
    }

    fun onFrame(width: Int, height: Int, blocks: List<OcrBlock>) {
        val now = clock()
        reader.onFrame(width, height, blocks, now)
        val stuck = blocks.isNotEmpty() && (!reader.hasText(now) || reader.leftOut(now))
        stuckSince = if (stuck) stuckSince ?: now else null
    }

    /** There has been text in view for a while that can't be read: aiming help is useful. */
    val needsAiming: Boolean get() = stuckSince?.let { clock() - it >= STUCK_MILLIS } == true

    /** Follows the speaker, to notice when something else cuts off what is being read. */
    fun onSpeech(s: SpeechState) {
        val mine = isMine(s)
        if (heard && !mine && s.speaking) reader.takeBack()
        heard = mine && s.speaking
    }

    /** Starts over: what is in view is read again. */
    fun reset() {
        reader.reset()
        stuckSince = null
        sayUntil = 0
        sentences = emptyList()
        heard = false
        _text.value = ""
    }

    override val reading: Boolean get() = speaker.state.value.let { it.speaking && isMine(it) }

    override fun togglePause() = pause()

    /** Quiet until there is something new in view. */
    override fun pause() {
        reader.hush()
        speaker.stop()
    }

    override fun repeat() {
        if (_text.value.isNotEmpty()) speaker.speak(_text.value)
    }

    /** On to the next lines in view. */
    override fun next() = speaker.stop()

    override fun previous() = repeat()

    companion object {
        const val TAG = "ReadAloud.Live"

        /** Time for the speaker to report that it is speaking. */
        private const val START_MILLIS = 500L
        private const val STUCK_MILLIS = 2_500L
    }
}
