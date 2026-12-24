package dev.readaloud.ui.find

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.readaloud.BuildConfig
import dev.readaloud.camera.TextFrameAnalyzer
import dev.readaloud.ocr.Box
import dev.readaloud.ocr.WordFinder
import dev.readaloud.ui.voice.Feedback
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalSpeaker
import kotlinx.coroutines.delay

/** Where the word is, in a picture of [width] by [height]. */
class Mark(val box: Box, val width: Int, val height: Int)

/** Looks for [name] in what [analyzer] sees, and says where it is. */
class Finding internal constructor(
    val name: String,
    /** The part of a frame of this size that is on screen. */
    private val view: (width: Int, height: Int) -> Box,
    private val say: (String) -> Unit
) {
    private var finder = WordFinder(name, SystemClock.elapsedRealtime())

    /** What was said last. */
    var shown by mutableStateOf("Looking for $name")
        private set

    /** The word in the newest camera frame, or in a still picture. */
    var mark by mutableStateOf<Mark?>(null)
        private set

    val analyzer =
        TextFrameAnalyzer { w, h, blocks, _ ->
            val now = SystemClock.elapsedRealtime()
            val said = finder.onFrame(w, h, blocks, now, view(w, h))
            mark = finder.box(now)?.let { Mark(it, w, h) }
            if (said != null) tell(said)
        }

    /** Nearer the middle and larger is higher: 0 to 1, or null when it is not in view. */
    internal fun level(): Float? = if (analyzer.enabled) finder.level(SystemClock.elapsedRealtime()) else null

    fun status() = finder.status(SystemClock.elapsedRealtime())

    /** Stops looking at the camera, and looks in [picture] instead. True if the word is there. */
    suspend fun lookIn(picture: Bitmap): Boolean {
        analyzer.enabled = false
        mark = null
        val blocks = analyzer.read(picture)
        if (analyzer.enabled) return false // back to the camera already
        val match = WordFinder.find(name, picture.width, blocks)
        mark = match?.let { Mark(it.second, picture.width, picture.height) }
        tell(match?.let { "Found. ${it.first}. It has a box around it." } ?: "I can't find $name in this picture.")
        return match != null
    }

    /** Looks at the camera again. */
    fun lookAround() {
        finder = WordFinder(name, SystemClock.elapsedRealtime())
        mark = null
        shown = "Looking for $name"
        analyzer.enabled = true
    }

    private fun tell(text: String) {
        // scripts/e2e.sh checks this line. Debug builds only.
        if (BuildConfig.DEBUG) Log.i("ReadAloud.Find", "find: $text")
        shown = text
        say(text)
    }
}

/** Looks for [name] while on screen, with beeps that get faster and higher near it. Null does nothing. */
@Composable
fun rememberFinding(name: String?, view: (width: Int, height: Int) -> Box = { w, h -> Box(0, 0, w, h) }): Finding? {
    val speaker by rememberUpdatedState(LocalSpeaker.current)
    val feedback = LocalFeedback.current
    val currentView by rememberUpdatedState(view)
    val finding =
        remember(name) { name?.let { n -> Finding(n, { w, h -> currentView(w, h) }, { speaker.speak(it) }) } }
    DisposableEffect(finding) {
        onDispose {
            finding?.analyzer?.enabled = false
            finding?.analyzer?.close()
        }
    }
    LaunchedEffect(finding) {
        while (finding != null) {
            val level = finding.level()
            if (level == null) {
                delay(100)
                continue
            }
            if (!speaker.state.value.speaking) {
                feedback.pitch(level)
                feedback.haptic(Feedback.Haptic.TICK)
            }
            delay((900 - 750 * level).toLong())
        }
    }
    return finding
}
