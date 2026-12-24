package dev.readaloud.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.readaloud.FakeSpeaker
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.ActivationMode
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()

    private val speaker = FakeSpeaker()
    private val activated = mutableListOf<String>()

    private fun show(mode: ActivationMode = ActivationMode.TAP, sounds: Boolean = true) {
        rule.enableAccessibilityChecks()
        rule.setContent {
            CompositionLocalProvider(
                LocalSpeaker provides speaker,
                LocalVoiceSettings provides VoiceSettings(activationMode = mode, earcons = sounds)
            ) {
                ReadAloudTheme {
                    Surface(Modifier.fillMaxSize()) {
                        HomeScreen(
                            onReadText = { activated += "Read text" },
                            onMagnifier = { activated += "Magnifier" },
                            onReadPhoto = { activated += "Read a photo" },
                            onSettings = { activated += "Settings" },
                            onHelp = { activated += "Help" }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun button(label: String) = rule.onNodeWithContentDescription(label)

    @Test
    fun announcesScreenOnOpen() {
        show()
        assertTrue(speaker.spoken.first().startsWith("Read Aloud. Five buttons"))
    }

    @Test
    fun tapActsImmediatelyInTapMode() {
        show()
        button("Settings").performTouchInput { click() }
        assertEquals(listOf("Settings"), activated)
    }

    @Test
    fun restingSpeaksNameThenHelpAndDoesNotAct() {
        show()
        button("Help").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        assertEquals("Help", speaker.last)
        rule.mainClock.advanceTimeBy(700)
        assertEquals("Hear how to use Read Aloud.", speaker.last)
        button("Help").performTouchInput {
            advanceEventTime(1000)
            up()
        }
        rule.waitForIdle()
        assertTrue(activated.isEmpty())
    }

    @Test
    fun slidingAcrossButtonsSpeaksEachAndDoesNotAct() {
        show()
        val top = button("Read text").fetchSemanticsNode().boundsInRoot
        val bottom = button("Help").fetchSemanticsNode().boundsInRoot
        button("Read text").performTouchInput {
            down(center)
            // From the middle of "Read text" down to "Help", through the buttons between.
            val dy = bottom.center.y - top.center.y
            for (i in 1..20) moveBy(androidx.compose.ui.geometry.Offset(0f, dy / 20))
            up()
        }
        rule.waitForIdle()
        assertEquals(listOf("Magnifier", "Read a photo", "Settings", "Help"), speaker.spoken.drop(1))
        assertTrue(activated.isEmpty())
    }

    @Test
    fun doubleTapModeTouchSpeaksDoubleTapActs() {
        show(ActivationMode.DOUBLE_TAP)
        assertTrue(speaker.spoken.first().contains("double tap anywhere"))
        button("Read a photo").performTouchInput { click() }
        // Spoken once the double-tap window has passed.
        rule.mainClock.advanceTimeBy(500)
        assertEquals("Read a photo", speaker.last)
        assertTrue(activated.isEmpty())
        rule.mainClock.advanceTimeBy(1000)
        // Double tap somewhere else on the screen: acts on the focused button.
        button("Help").performTouchInput { doubleClick() }
        assertEquals(listOf("Read a photo"), activated)
    }

    @Test
    fun soundsOffSaysNoNamesButTapsActAndHoldingHelps() {
        show(sounds = false)
        button("Settings").performTouchInput { click() }
        assertEquals(listOf("Settings"), activated)
        button("Help").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        assertTrue("app spoke: ${speaker.spoken}", speaker.spoken.isEmpty())
        rule.mainClock.advanceTimeBy(700)
        assertEquals(listOf("Hear how to use Read Aloud."), speaker.spoken)
        button("Help").performTouchInput {
            advanceEventTime(1000)
            up()
        }
        rule.waitForIdle()
        assertEquals(listOf("Settings"), activated)
    }

    @Test
    fun talkBackClickActionStillWorks() {
        show()
        button("Read text").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("Read text"), activated)
    }
}
