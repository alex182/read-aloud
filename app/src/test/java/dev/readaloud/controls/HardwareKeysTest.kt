package dev.readaloud.controls

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import dev.readaloud.ui.voice.VoiceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareKeysTest {
    private class QuietSpeaker : Speaker {
        override val state = MutableStateFlow(SpeechState(ready = true))
        override var rate = 1f
        var stops = 0

        override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
            state.value = state.value.copy(speaking = true)
        }

        override fun stop() {
            stops++
            state.value = state.value.copy(speaking = false)
        }
    }

    private class Controls(override var reading: Boolean = true) : PlaybackControls {
        val calls = mutableListOf<String>()

        override fun togglePause() {
            calls += "toggle"
        }

        override fun pause() {
            calls += "pause"
        }

        override fun repeat() {
            calls += "repeat"
        }

        override fun next() {
            calls += "next"
        }

        override fun previous() {
            calls += "previous"
        }
    }

    private val speaker = QuietSpeaker()
    private var settings = VoiceSettings()
    private val volume = mutableListOf<Int>()
    private val controls = Controls()
    private val keys = HardwareKeys(speaker, { settings }) { volume += it }.also { it.controls = controls }

    private fun speaking() = speaker.speak("Hello.", true, 0)

    /** A short press; returns whether each event was used. */
    private fun tap(code: Int) = listOf(keys.onKey(code, ACTION_DOWN, 0), keys.onKey(code, ACTION_UP, 0))

    private fun hold(code: Int, repeats: Int): List<Boolean> = buildList {
        add(keys.onKey(code, ACTION_DOWN, 0))
        for (i in 1..repeats) add(keys.onKey(code, ACTION_DOWN, i))
        add(keys.onKey(code, ACTION_UP, 0))
    }

    @Test
    fun quietAppLeavesVolumeKeysAlone() {
        assertEquals(listOf(false, false), tap(KEYCODE_VOLUME_DOWN))
        assertEquals(listOf(false, false), tap(KEYCODE_VOLUME_UP))
        assertTrue(controls.calls.isEmpty())
    }

    @Test
    fun whileReadingVolumeDownPausesAndVolumeUpRepeats() {
        speaking()
        assertEquals(listOf(true, true), tap(KEYCODE_VOLUME_DOWN))
        speaking()
        assertEquals(listOf(true, true), tap(KEYCODE_VOLUME_UP))
        assertEquals(listOf("pause", "repeat"), controls.calls)
        assertTrue(volume.isEmpty())
    }

    @Test
    fun holdingAKeyChangesTheVolumeInstead() {
        speaking()
        assertTrue(hold(KEYCODE_VOLUME_UP, 8).all { it })
        assertEquals(listOf(1, 1, 1), volume) // repeats 1, 4 and 8
        assertTrue(controls.calls.isEmpty())
    }

    @Test
    fun announcementsStopOnVolumeDownAndVolumeUpIsJustVolume() {
        controls.reading = false
        speaking()
        assertEquals(listOf(false, false), tap(KEYCODE_VOLUME_UP))
        assertEquals(listOf(true, true), tap(KEYCODE_VOLUME_DOWN))
        assertEquals(1, speaker.stops)
        assertTrue(controls.calls.isEmpty())
    }

    @Test
    fun volumeKeysSettingOff() {
        settings = settings.copy(volumeKeys = false)
        speaking()
        assertEquals(listOf(false, false), tap(KEYCODE_VOLUME_DOWN))
        assertTrue(controls.calls.isEmpty())
    }

    @Test
    fun otherKeysPassThrough() {
        speaking()
        assertFalse(keys.onKey(android.view.KeyEvent.KEYCODE_BACK, ACTION_DOWN, 0))
    }

    @Test
    fun headsetButton() {
        assertTrue(keys.onMedia(MediaCommand.PLAY_PAUSE))
        assertTrue(keys.onMedia(MediaCommand.NEXT))
        assertTrue(keys.onMedia(MediaCommand.PLAY)) // not speaking: resumes
        speaking()
        assertFalse(keys.onMedia(MediaCommand.PLAY)) // already speaking
        assertTrue(keys.onMedia(MediaCommand.PAUSE))
        assertEquals(listOf("toggle", "next", "toggle", "pause"), controls.calls)
    }

    @Test
    fun headsetWithNothingToRead() {
        keys.controls = null
        assertFalse(keys.onMedia(MediaCommand.PLAY_PAUSE))
        speaking()
        assertTrue(keys.onMedia(MediaCommand.PLAY_PAUSE))
        assertEquals(1, speaker.stops)
        assertFalse(keys.onMedia(MediaCommand.NEXT))
    }

    @Test
    fun headsetSettingOff() {
        settings = settings.copy(headsetButton = false)
        speaking()
        assertFalse(keys.onMedia(MediaCommand.PLAY_PAUSE))
        assertTrue(controls.calls.isEmpty())
    }
}
