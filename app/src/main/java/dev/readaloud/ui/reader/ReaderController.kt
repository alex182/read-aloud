package dev.readaloud.ui.reader

import android.graphics.Bitmap
import android.util.Log
import dev.readaloud.BuildConfig
import dev.readaloud.camera.ImageSource
import dev.readaloud.controls.PlaybackControls
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.speech.SentenceSplitter
import dev.readaloud.speech.Speaker
import dev.readaloud.ui.voice.Feedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ReaderPhase {
    /** Camera showing, ready to read. */
    AIMING,

    /** Taking the picture and recognizing text. */
    WORKING,

    /** Text found: reading it, paused, or finished. */
    RESULT
}

data class ReaderUi(
    val phase: ReaderPhase = ReaderPhase.AIMING,
    val sentences: List<String> = emptyList(),
    val current: Int = 0,
    val speaking: Boolean = false,
    val finished: Boolean = false,
    /** While working on a document: "Page 2 of 5". */
    val progress: String? = null,
    /** Why the last try found no text; shown when the voice is off. */
    val problem: String? = null,
    /** Pages already read, that the next picture adds to. */
    val pages: Int = 0
)

/**
 * Capture → OCR → speech, and the controls while reading. Speech can be interrupted by anything
 * else the app says (a button name, say); the reader keeps its place and resumes from there.
 */
class ReaderController(
    private val speaker: Speaker,
    private val ocr: OcrEngine,
    private val feedback: Feedback,
    private val scope: CoroutineScope,
    /** Short messages ("Paused."); defaults to [speaker]. With TalkBack on they go to TalkBack. */
    private val voice: Speaker = speaker
) : PlaybackControls {
    private val _ui = MutableStateFlow(ReaderUi())
    val ui: StateFlow<ReaderUi> = _ui.asStateFlow()
    private var text = ""
    private var job: Job? = null

    /** The text on screen, line by line as printed. */
    val lines: List<String> get() = text.lines().map(String::trim).filter(String::isNotEmpty)

    /** Reads the same picture or file again, once there is one. */
    private var again: ((intro: String) -> Unit)? = null

    /** The text of the pages before the one being read or added. */
    private var earlier = ""

    /** How many pages [earlier] has. */
    private var pages = 0

    /** Goes back to the text as it was before [nextPage]. */
    private var undoPage: (() -> Unit)? = null

    init {
        // Follow the speaker while it is saying our text.
        scope.launch {
            speaker.state.collect { s ->
                val ours = s.sentences.isNotEmpty() && s.sentences == _ui.value.sentences
                _ui.update { u ->
                    when {
                        u.phase != ReaderPhase.RESULT -> u

                        ours && s.speaking -> u.copy(current = s.currentSentence, speaking = true, finished = false)

                        ours && u.speaking && s.currentSentence == u.sentences.lastIndex && !stopping ->
                            u.copy(speaking = false, finished = true)

                        else -> u.copy(speaking = false)
                    }
                }
                if (!s.speaking) stopping = false
            }
        }
    }

    @Volatile
    private var stopping = false

    fun read(source: ImageSource) {
        if (_ui.value.phase == ReaderPhase.WORKING) {
            voice.speak("Still working.")
            return
        }
        start(source)
    }

    private fun start(source: ImageSource, samePicture: Boolean = false, intro: String? = null) {
        if (!samePicture) again = null
        speaker.stop()
        _ui.value = ReaderUi(phase = ReaderPhase.WORKING, pages = pages)
        if (intro != null) voice.speak(intro)
        job =
            scope.launch {
                val slow = launch {
                    delay(2_000)
                    voice.speak("One moment.")
                }
                val bitmap =
                    try {
                        source.capture().also { if (!samePicture) feedback.earcon(Feedback.Earcon.CAPTURED) }
                    } catch (t: Throwable) {
                        Log.e(TAG, "capture failed", t)
                        slow.cancel()
                        fail("The camera could not take a picture. Try again.")
                        return@launch
                    }
                // The same picture, for trying the other model on it.
                again = { start(ImageSource { bitmap }, samePicture = true, intro = it) }
                feedback.earcon(Feedback.Earcon.WORKING)
                val result =
                    try {
                        ocr.recognize(bitmap)
                    } catch (t: Throwable) {
                        Log.e(TAG, "OCR failed", t)
                        slow.cancel()
                        fail("Something went wrong reading the picture. Try again.")
                        return@launch
                    }
                slow.cancel()
                if (result.isEmpty) {
                    fail(noTextHint(bitmap))
                    return@launch
                }
                show(result.text)
            }
    }

    /**
     * Reads text that [load] produces (a photo, a PDF). [load] may report progress, which is
     * shown and, for slow documents, spoken ("Page 2 of 5").
     */
    fun readDocument(
        intro: String?,
        nothing: String = "No text found in this file.",
        load: suspend (progress: (String) -> Unit) -> String
    ) {
        again = { readDocument(it, nothing, load) }
        speaker.stop()
        _ui.value = ReaderUi(phase = ReaderPhase.WORKING)
        if (intro != null) voice.speak(intro)
        job =
            scope.launch {
                val text =
                    try {
                        load { p ->
                            _ui.update { it.copy(progress = p) }
                            if (!speaker.state.value.speaking) voice.speak(p)
                        }
                    } catch (t: Throwable) {
                        if (t is kotlinx.coroutines.CancellationException) throw t
                        Log.e(TAG, "document failed", t)
                        fail("This file could not be opened.")
                        return@launch
                    }
                if (text.isBlank()) {
                    fail(nothing)
                    return@launch
                }
                show(text)
            }
    }

    private fun show(found: String) {
        text = if (pages == 0) found else "$earlier\n\nPage ${pages + 1}.\n\n$found"
        undoPage = null
        // Start at the new page; swiping back goes to the ones before.
        val start = if (pages == 0) 0 else SentenceSplitter.split(earlier).size
        // scripts/e2e.sh checks this line. Debug builds only: what the user reads stays private.
        if (BuildConfig.DEBUG) Log.i(TAG, "reading: " + found.replace(Regex("\\s+"), " ").take(1000))
        feedback.earcon(Feedback.Earcon.DONE)
        _ui.value =
            ReaderUi(
                phase = ReaderPhase.RESULT,
                sentences = SentenceSplitter.split(text),
                current = start,
                speaking = speaker.enabled,
                pages = pages
            )
        speaker.speak(text, startSentence = start)
    }

    private fun fail(message: String) {
        feedback.earcon(Feedback.Earcon.ERROR)
        _ui.value = ReaderUi(phase = ReaderPhase.AIMING, problem = message, pages = pages)
        voice.speak(message)
    }

    /** Tap on the text: pause, resume, or (when finished) start again. */
    override fun togglePause() {
        val u = _ui.value
        if (u.phase != ReaderPhase.RESULT) return
        when {
            u.speaking -> pause()
            u.finished -> from(0)
            else -> from(u.current)
        }
    }

    override fun pause() {
        if (_ui.value.speaking) {
            stopping = true
            speaker.stop()
            voice.speak("Paused.")
        }
    }

    /** Pauses without saying so: something else is about to be said. */
    fun hush() {
        stopping = true
        speaker.stop()
    }

    fun stop() {
        stopping = true
        speaker.stop()
        voice.speak("Stopped.")
    }

    override val reading: Boolean get() = _ui.value.phase == ReaderPhase.RESULT

    override fun next() = step(+1)

    override fun previous() = step(-1)

    override fun repeat() {
        if (reading) from(_ui.value.current)
    }

    fun restart() = from(0)

    private fun step(d: Int) {
        val u = _ui.value
        if (u.phase != ReaderPhase.RESULT) return
        val target = u.current + d
        when {
            target < 0 -> {
                feedback.earcon(Feedback.Earcon.ERROR)
                from(0)
            }

            target > u.sentences.lastIndex -> {
                feedback.earcon(Feedback.Earcon.ERROR)
                stopping = true
                speaker.stop()
                voice.speak("End of text.")
                _ui.update { it.copy(current = it.sentences.lastIndex, speaking = false, finished = true) }
            }

            else -> from(target)
        }
    }

    private fun from(index: Int) {
        _ui.update { it.copy(current = index, speaking = speaker.enabled, finished = false) }
        speaker.speak(text, startSentence = index)
    }

    /**
     * Turns the voice on or off; [save] applies the setting. Off stops reading and keeps the
     * place; on carries on from there.
     */
    fun switchVoice(on: Boolean, save: () -> Unit) {
        if (on) {
            save()
            stopping = false
            val u = _ui.value
            if (reading) from(if (u.finished) 0 else u.current) else voice.speak("Voice on.")
        } else {
            stopping = true
            speaker.stop()
            voice.speak("Voice off.")
            save()
        }
    }

    /**
     * The OCR model was swapped. Reads the picture on screen, or the one being worked on, again
     * with the new one; while aiming, the next picture uses it.
     */
    fun modelChanged(name: String) {
        val redo = again?.takeIf { _ui.value.phase != ReaderPhase.AIMING }
        if (redo == null) {
            voice.speak("Using $name.")
            return
        }
        job?.cancel()
        stopping = true
        redo("Reading again with $name.")
    }

    /** Back to the camera for another picture. */
    fun newPicture() {
        job?.cancel()
        again = null
        earlier = ""
        pages = 0
        undoPage = null
        stopping = true
        speaker.stop()
        _ui.value = ReaderUi()
    }

    /** Back to the camera for another page, which is added to the text. */
    fun nextPage() {
        val u = _ui.value
        if (u.phase != ReaderPhase.RESULT) return
        val before = Triple(earlier, pages, again)
        val whole = text
        undoPage = {
            text = whole
            earlier = before.first
            pages = before.second
            again = before.third
            _ui.value = u.copy(speaking = false)
        }
        earlier = text
        pages++
        again = null
        stopping = true
        speaker.stop()
        _ui.value = ReaderUi(pages = pages)
    }

    /** Leaves out the page [nextPage] was going to add, and shows the text again, paused. */
    fun backToText() {
        val undo = undoPage ?: return
        job?.cancel()
        undoPage = null
        speaker.stop()
        undo()
        voice.speak("Back to the text. Tap to go on.")
    }

    /** A hint for an empty result, from what the picture looks like. */
    private fun noTextHint(b: Bitmap): String {
        val brightness = meanLuminance(b)
        return when {
            brightness < 40 ->
                "No text found. It looks very dark. " +
                    "Turn on the light with the button at the bottom left, and try again."

            brightness > 235 -> "No text found. The picture is very bright. Tilt the phone a little to avoid glare."

            else -> "No text found. Hold the phone flat, a little higher above the text, keep it still, and try again."
        }
    }

    private fun meanLuminance(b: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(b, 32, 32, true)
        var sum = 0L
        for (y in 0 until 32) {
            for (x in 0 until 32) {
                val c = small.getPixel(x, y)
                sum += (299 * ((c shr 16) and 0xFF) + 587 * ((c shr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
            }
        }
        if (small !== b) small.recycle()
        return (sum / 1024).toInt()
    }

    companion object {
        const val TAG = "ReadAloud.Reader"
    }
}
