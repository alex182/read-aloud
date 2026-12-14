package dev.readaloud

import android.app.Application
import dev.readaloud.speech.PiperSpeaker
import dev.readaloud.speech.Speaker

class ReadAloudApp : Application() {
    /** Created at startup so the voice model loads while the first screen draws. */
    lateinit var speaker: Speaker
        private set

    override fun onCreate() {
        super.onCreate()
        speaker = PiperSpeaker(this)
    }
}
