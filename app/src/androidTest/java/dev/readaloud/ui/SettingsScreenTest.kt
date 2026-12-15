package dev.readaloud.ui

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
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.readaloud.FakeSpeaker
import dev.readaloud.ui.settings.SettingsSectionScreen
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
class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val speaker = FakeSpeaker()
    private var settings by mutableStateOf(VoiceSettings())

    private fun show(section: Int) {
        rule.enableAccessibilityChecks()
        rule.setContent {
            CompositionLocalProvider(LocalSpeaker provides speaker, LocalVoiceSettings provides settings) {
                ReadAloudTheme {
                    Surface(Modifier.fillMaxSize()) {
                        SettingsSectionScreen(section, onChange = { settings = it }, onBack = {})
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun announcesEveryValue() {
        show(0)
        assertTrue(
            speaker.spoken.first(),
            speaker.spoken.first().contains("Speaking speed: Normal. Text size: Large. Text colors: White on black.")
        )
    }

    @Test
    fun tapCyclesTheValueAndSaysIt() {
        show(0)
        rule.onNodeWithContentDescription("Speaking speed: Normal").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(1.25f, settings.speechRate)
        assertEquals("Speaking speed: Fast", speaker.last)
        rule.onNodeWithContentDescription("Speaking speed: Fast").assertExists()
    }

    @Test
    fun turningSoundsOffSilencesTheMenusAtOnce() {
        show(1)
        val said = speaker.spoken.size
        rule.onNodeWithContentDescription("Feedback: Vibration and sounds").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(false, settings.earcons)
        rule.onNodeWithContentDescription("Keys: Volume and headset").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(false, settings.headsetButton)
        assertEquals(said, speaker.spoken.size)
    }

    @Test
    fun switchingToDoubleTapTakesEffectAtOnce() {
        show(1)
        rule.onNodeWithContentDescription("Buttons: Tap to use").performTouchInput { click() }
        rule.waitForIdle()
        assertEquals(ActivationMode.DOUBLE_TAP, settings.activationMode)
        // Now a single tap only speaks; it doesn't change the setting back.
        rule.onNodeWithContentDescription("Buttons: Double tap to use").performTouchInput { click() }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals(ActivationMode.DOUBLE_TAP, settings.activationMode)
        assertEquals("Buttons: Double tap to use", speaker.last)
    }
}
