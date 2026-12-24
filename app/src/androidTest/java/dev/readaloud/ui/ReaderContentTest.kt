package dev.readaloud.ui

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.readaloud.FakeSpeaker
import dev.readaloud.camera.ImageSource
import dev.readaloud.ocr.Box
import dev.readaloud.ocr.MlKitOcrEngine
import dev.readaloud.ocr.OcrBlock
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.OcrLine
import dev.readaloud.ocr.OcrResult
import dev.readaloud.ocr.SwappableOcr
import dev.readaloud.ui.reader.LiveReading
import dev.readaloud.ui.reader.ReaderContent
import dev.readaloud.ui.reader.ReaderController
import dev.readaloud.ui.reader.rememberReaderController
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.VoiceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderContentTest {
    @get:Rule val rule = createComposeRule()

    private val speaker = FakeSpeaker()
    private var settings by mutableStateOf(VoiceSettings())
    private var liveText by mutableStateOf<String?>(null)
    private lateinit var controller: ReaderController

    private fun asset(name: String): Bitmap =
        InstrumentationRegistry.getInstrumentation().context.assets.open("ocr/$name.png").use {
            BitmapFactory.decodeStream(it)
        }

    private fun show(ocr: OcrEngine = MlKitOcrEngine(), image: () -> Bitmap) {
        rule.enableAccessibilityChecks()
        rule.setContent {
            CompositionLocalProvider(LocalSpeaker provides speaker, LocalVoiceSettings provides settings) {
                ReadAloudTheme {
                    Surface(Modifier.fillMaxSize()) {
                        controller = rememberReaderController(ocr)
                        ReaderContent(
                            controller = controller,
                            source = { ImageSource { image() } },
                            onBack = {},
                            light = false,
                            onLight = {},
                            ocr = ocr,
                            onSettings = {
                                settings = it
                                speaker.enabled = it.speech
                            },
                            liveText = liveText,
                            preview = {}
                        )
                    }
                }
            }
        }
    }

    private fun readAndWait() {
        rule.onNodeWithContentDescription("Read").performTouchInput { click() }
        rule.waitUntil(15_000) { speaker.spoken.any { it.contains("AMOXICILLIN") || it.startsWith("No text") } }
        rule.waitForIdle()
    }

    @Test
    fun tapReadsTheTextAloud() {
        show { asset("medicine") }
        readAndWait()
        val text = speaker.calls.last { it.text.contains("AMOXICILLIN") }
        assertEquals(0, text.startSentence)
        assertTrue(text.text.contains("Do not take with alcohol."))
        // The result view replaced the camera; tapping it pauses.
        rule.onNodeWithContentDescription("Pause").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals("Paused.", speaker.last)
    }

    @Test
    fun swipesStepThroughSentences() {
        show { asset("medicine") }
        readAndWait()
        val area = rule.onNodeWithContentDescription("Pause")
        area.performTouchInput { swipeRight(durationMillis = 150) }
        rule.waitForIdle()
        assertEquals(1, speaker.calls.last().startSentence)
        area.performTouchInput { swipeRight(durationMillis = 150) }
        rule.waitForIdle()
        assertEquals(2, speaker.calls.last().startSentence)
        area.performTouchInput { swipeLeft(durationMillis = 150) }
        rule.waitForIdle()
        assertEquals(1, speaker.calls.last().startSentence)
        area.performTouchInput { swipeDown(durationMillis = 150) }
        rule.waitForIdle()
        assertEquals("Stopped.", speaker.last)
    }

    @Test
    fun finishedTextReadsAgainOnTap() {
        show { asset("medicine") }
        readAndWait()
        rule.runOnIdle { speaker.finish() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Read again").performTouchInput { click() }
        rule.waitForIdle()
        assertTrue(speaker.last!!.contains("AMOXICILLIN"))
        assertEquals(0, speaker.calls.last().startSentence)
    }

    private fun tap(label: String) {
        rule.onNodeWithContentDescription(label).performTouchInput { click() }
        rule.waitForIdle()
    }

    @Test
    fun voiceSwitchStopsReadingAndCarriesOnFromTheSamePlace() {
        show { asset("medicine") }
        readAndWait()
        rule.onNodeWithContentDescription("Pause").performTouchInput { swipeRight(durationMillis = 150) }
        rule.waitForIdle()
        tap("Voice on")
        assertEquals("Voice off.", speaker.last)
        assertEquals(false, settings.speech)
        val said = speaker.calls.size
        rule.onNodeWithContentDescription("Text, voice is off").performTouchInput { swipeRight(durationMillis = 150) }
        rule.waitForIdle()
        assertEquals(said, speaker.calls.size)
        tap("Voice off")
        assertTrue(speaker.last!!.contains("AMOXICILLIN"))
        assertEquals(2, speaker.calls.last().startSentence)
        rule.onNodeWithContentDescription("Pause").assertExists()
        rule.runOnIdle { speaker.finish() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Read again").assertExists()
    }

    @Test
    fun withVoiceOffTextAndProblemsAreShownSilently() {
        settings = VoiceSettings(speech = false)
        speaker.enabled = false
        var blank = true
        show {
            if (blank) {
                Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 10, 10)) }
            } else {
                asset("medicine")
            }
        }
        tap("Read")
        rule.waitUntil(15_000) { controller.ui.value.problem != null }
        rule.onNodeWithText("No text found. It looks very dark.", substring = true).assertExists()
        blank = false
        tap("Read")
        rule.waitUntil(15_000) { controller.reading }
        rule.onNodeWithContentDescription("Text, voice is off").assertExists()
        assertTrue(speaker.calls.isEmpty())
    }

    /** Reads every picture as the name of the model in use. */
    private class TwoModels : SwappableOcr {
        override val model = MutableStateFlow(OcrModel.PADDLE)

        override fun use(model: OcrModel) {
            this.model.value = model
        }

        override fun useDefault() = use(OcrModel.PADDLE)

        override suspend fun recognize(bitmap: Bitmap) =
            OcrResult(emptyList<OcrBlock>(), "Text from ${model.value.title}", 1, bitmap.width, bitmap.height)
    }

    @Test
    fun swappingTheModelReadsTheSamePictureAgain() {
        var pictures = 0
        show(TwoModels()) {
            pictures++
            asset("sign")
        }
        tap("Read")
        rule.waitUntil(5_000) { speaker.last == "Text from Paddle" }
        tap("More")
        tap("Use ML Kit")
        rule.waitUntil(5_000) { speaker.last == "Text from ML Kit" }
        assertEquals(1, pictures)
        assertTrue("Reading again with ML Kit." in speaker.spoken)
        // While aiming it only changes what the next picture uses.
        tap("New picture")
        tap("ML Kit")
        assertEquals("Using Paddle.", speaker.last)
        assertEquals(1, pictures)
        tap("Read")
        rule.waitUntil(5_000) { speaker.last == "Text from Paddle" }
        assertEquals(2, pictures)
    }

    private fun clipboard(): String {
        var text = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
            text = clip?.getItemAt(0)?.text?.toString().orEmpty()
        }
        return text
    }

    @Test
    fun copiesALineOrEverything() {
        show { asset("medicine") }
        readAndWait()
        val all = controller.lines
        tap("More")
        assertEquals(false, controller.ui.value.speaking)
        tap("Copy")
        val line = all.first { it.startsWith("Do not take") }
        tap(line)
        assertEquals("Copied line ${all.indexOf(line) + 1}.", speaker.last)
        assertEquals("Do not take with alcohol.", clipboard())
        tap("Copy all")
        assertEquals(all.joinToString("\n"), clipboard())
        assertTrue("AMOXICILLIN 500 MG" in clipboard())
        tap("Back")
        tap("Back to text")
        rule.onNodeWithContentDescription("Resume").assertExists()
    }

    @Test
    fun holdingAFingerOnTextCopiesIt() {
        show { asset("medicine") }
        readAndWait()
        val sentence = controller.ui.value.sentences.first { it.startsWith("Do not take") }
        val area = rule.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
        val at = rule.onNodeWithText(sentence, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithContentDescription("Pause").performTouchInput {
            down(at - area.topLeft)
            advanceEventTime(1_500)
            move()
            up()
        }
        rule.waitForIdle()
        assertEquals("Copied: $sentence", speaker.last)
        assertEquals(sentence, clipboard())
        // Neither paused by a tap nor lost: it goes on from the same place.
        rule.onNodeWithContentDescription("Resume").assertExists()
    }

    @Test
    fun pagesAreAddedToOneText() {
        var page = "medicine"
        show { asset(page) }
        readAndWait()
        val first = speaker.last!!
        val sentences = controller.ui.value.sentences.size
        page = "sign"
        tap("Next page")
        assertEquals("Page 2. Point the camera at the next page, and tap.", speaker.last)
        // Changing one's mind loses nothing.
        tap("Back to text")
        assertEquals(sentences, controller.ui.value.sentences.size)
        rule.onNodeWithContentDescription("Resume").assertExists()
        tap("Next page")
        tap("Read")
        rule.waitUntil(15_000) { controller.reading }
        rule.waitForIdle()
        assertTrue(speaker.last!!.startsWith(first))
        assertEquals("Page 2.", controller.ui.value.sentences[sentences])
        assertEquals(sentences, speaker.calls.last().startSentence)
        assertTrue(speaker.last!!.contains("PLATFORM 2"))
        // Starting over forgets the pages.
        tap("New picture")
        tap("Read")
        rule.waitUntil(15_000) { controller.reading }
        assertTrue(!speaker.last!!.contains("AMOXICILLIN"))
    }

    @Test
    fun blankPictureGivesAHint() {
        show { Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(120, 110, 100)) } }
        readAndWait()
        assertTrue(speaker.last!!.startsWith("No text found. Hold the phone flat"))
        rule.onNodeWithContentDescription("Read").assertExists()
    }

    @Test
    fun darkPictureSuggestsTheLight() {
        show { Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 10, 10)) } }
        readAndWait()
        assertTrue(speaker.last!!.contains("very dark"))
    }

    private fun sign(text: String) = Box(200, 800, 900, 860).let {
        listOf(OcrBlock(listOf(OcrLine(text, it, 0.9f)), it))
    }

    @Test
    fun liveReadingSpeaksShowsAndHushes() {
        var now = 10_000L
        val live = LiveReading(speaker) { now }

        fun see(text: String, frames: Int) = repeat(frames) {
            now += 600
            live.onFrame(1080, 1920, sign(text))
            live.onSpeech(speaker.state.value)
        }
        see("Waiting room", 2)
        assertEquals("Waiting room", speaker.last)
        assertEquals("Waiting room", live.text.value)
        assertTrue(live.reading)
        // A button name cuts it off: it is read again afterwards.
        speaker.speak("Light on")
        live.onSpeech(speaker.state.value)
        speaker.finish()
        see("Waiting room", 2)
        assertEquals(listOf("Waiting room", "Light on", "Waiting room"), speaker.spoken)
        live.pause()
        assertEquals(false, live.reading)
        see("Waiting room", 4)
        assertEquals(3, speaker.calls.size)
        // Voice off: nothing spoken, but new text is still shown.
        speaker.enabled = false
        see("Way out", 4)
        assertEquals(3, speaker.calls.size)
        assertEquals("Way out", live.text.value)
    }

    @Test
    fun liveTextReplacesTheTapLabel() {
        liveText = ""
        show { asset("medicine") }
        rule.onNodeWithText("Looking for text").assertExists()
        liveText = "Waiting room"
        rule.onNodeWithText("Waiting room").assertExists()
        // Tapping still takes a full picture.
        readAndWait()
        rule.onNodeWithContentDescription("Pause").assertExists()
    }
}
