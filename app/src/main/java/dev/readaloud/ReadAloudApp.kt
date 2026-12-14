package dev.readaloud

import android.app.Application
import dev.readaloud.speech.PiperSpeaker
import dev.readaloud.speech.Speaker
import dev.readaloud.ui.voice.DeviceFeedback
import dev.readaloud.ui.voice.Feedback
import dev.readaloud.ui.voice.VoiceSettings

class ReadAloudApp : Application() {
    /** Created at startup so the voice model loads while the first screen draws. */
    lateinit var speaker: Speaker
        private set
    lateinit var feedback: Feedback
        private set

    /** Replaced by DataStore-backed settings in T11. */
    @Volatile
    var settings = VoiceSettings()

    override fun onCreate() {
        super.onCreate()
        speaker = PiperSpeaker(this)
        feedback = DeviceFeedback(this) { settings }
    }
}
