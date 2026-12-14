package dev.readaloud

import android.app.Application
import dev.readaloud.camera.ImageSource
import dev.readaloud.ocr.MlKitOcrEngine
import dev.readaloud.ocr.OcrEngine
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

    val ocr: OcrEngine by lazy { MlKitOcrEngine() }

    /** Debug builds only: replaces the camera with an image file (see MainActivity). */
    @Volatile
    var imageOverride: ImageSource? = null

    /** Replaced by DataStore-backed settings in T11. */
    @Volatile
    var settings = VoiceSettings()

    override fun onCreate() {
        super.onCreate()
        speaker = PiperSpeaker(this)
        feedback = DeviceFeedback(this) { settings }
    }
}
