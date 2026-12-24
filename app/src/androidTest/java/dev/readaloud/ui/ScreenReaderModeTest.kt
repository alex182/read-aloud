package dev.readaloud.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.readaloud.FakeSpeaker
import dev.readaloud.camera.ImageSource
import dev.readaloud.ocr.MlKitOcrEngine
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.reader.ReaderContent
import dev.readaloud.ui.reader.rememberReaderController
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.AnnouncementRegion
import dev.readaloud.ui.voice.Announcer
import dev.readaloud.ui.voice.InterfaceVoice
import dev.readaloud.ui.voice.LocalReadingSpeaker
import dev.readaloud.ui.voice.LocalScreenReader
import dev.readaloud.ui.voice.LocalSpeaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** T15: with TalkBack on, the app leaves the talking to TalkBack, except the text it reads. */
@RunWith(AndroidJUnit4::class)
class ScreenReaderModeTest {
    @get:Rule val rule = createComposeRule()

    private val speaker = FakeSpeaker()
    private val announcer = Announcer()

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.enableAccessibilityChecks()
        rule.setContent {
            CompositionLocalProvider(
                LocalSpeaker provides InterfaceVoice(speaker, { true }, announcer),
                LocalReadingSpeaker provides speaker,
                LocalScreenReader provides true
            ) {
                ReadAloudTheme {
                    Surface(Modifier.fillMaxSize()) {
                        content()
                        AnnouncementRegion(announcer)
                    }
                }
            }
        }
    }

    @Test
    fun screensAreAnnouncedByTalkBackNotTheApp() {
        show { HomeScreen(onReadText = {}, onMagnifier = {}, onReadPhoto = {}, onSettings = {}, onHelp = {}) }
        rule.waitForIdle()
        assertTrue("app spoke: ${speaker.spoken}", speaker.spoken.isEmpty())
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Read Aloud")).assertExists()
    }

    @Test
    fun readingUsesTheAppVoiceAndMessagesGoToTalkBack() {
        val image = InstrumentationRegistry.getInstrumentation().context.assets.open("ocr/medicine.png").use {
            BitmapFactory.decodeStream(it)
        }
        show {
            val controller = rememberReaderController(MlKitOcrEngine())
            ReaderContent(
                controller = controller,
                source = { ImageSource { image } },
                onBack = {},
                light = false,
                onLight = {},
                preview = {}
            )
        }
        rule.onNodeWithContentDescription("Read").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(15_000) { speaker.spoken.any { it.contains("AMOXICILLIN") } }
        assertEquals(1, speaker.calls.size) // only the text itself

        // Screen gestures are offered as TalkBack actions on the text.
        val text = rule.onNodeWithContentDescription("Pause")
        val actions = text.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(
            listOf("Next sentence", "Previous sentence", "Repeat sentence", "Start again", "Stop", "Copy sentence"),
            actions.map { it.label }
        )
        rule.runOnIdle { actions.first { it.label == "Next sentence" }.action() }
        assertEquals(1, speaker.calls.last().startSentence)

        text.performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals("Paused.", announcer.message.value)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Paused.")))
            .assertExists()
        assertTrue(speaker.spoken.none { it == "Paused." })
    }
}
