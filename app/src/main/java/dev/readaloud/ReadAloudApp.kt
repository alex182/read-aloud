package dev.readaloud

import android.app.Application
import android.graphics.Bitmap
import android.media.AudioManager
import dev.readaloud.camera.ImageSource
import dev.readaloud.controls.HardwareKeys
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.SelectedOcrEngine
import dev.readaloud.product.OpenFoodFacts
import dev.readaloud.product.ProductLookup
import dev.readaloud.settings.SettingsRepository
import dev.readaloud.speech.PiperSpeaker
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SwitchedSpeaker
import dev.readaloud.ui.voice.Announcer
import dev.readaloud.ui.voice.DeviceFeedback
import dev.readaloud.ui.voice.Feedback
import dev.readaloud.ui.voice.InterfaceVoice
import dev.readaloud.ui.voice.ScreenReaderMonitor
import dev.readaloud.ui.voice.VoiceSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class ReadAloudApp : Application() {
    /** Created at startup so the voice model loads while the first screen draws. */
    lateinit var speaker: Speaker
        private set

    /** [speaker] without its on/off switch. */
    lateinit var plainSpeaker: Speaker
        private set
    lateinit var feedback: Feedback
        private set
    lateinit var keys: HardwareKeys
        private set

    /** The app's own messages: [speaker], or the screen reader's live region while one is on. */
    lateinit var voice: Speaker
        private set

    /** For Help: speaks even with the voice turned off, since Help says how to turn it on. */
    lateinit var helpVoice: Speaker
        private set
    lateinit var screenReader: ScreenReaderMonitor
        private set
    val announcer = Announcer()

    val ocr: OcrEngine by lazy { SelectedOcrEngine(this) { settings } }
    val products: ProductLookup by lazy { OpenFoodFacts() }

    /** Debug builds only: replaces the camera with an image file (see MainActivity). */
    @Volatile
    var imageOverride: ImageSource? = null

    /** What [ReadScreenService] saw, until the screen that reads it closes. Never written to storage. */
    @Volatile
    var screenPicture: Bitmap? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: SettingsRepository
    private val _settings = MutableStateFlow(VoiceSettings())

    /** The current settings; the UI reads them through LocalVoiceSettings. */
    val settingsFlow: StateFlow<VoiceSettings> = _settings.asStateFlow()
    val settings: VoiceSettings get() = _settings.value

    override fun onCreate() {
        super.onCreate()
        repository = SettingsRepository(this)
        // A small file: read it before the first screen, so it never draws with the wrong settings.
        val saved = runBlocking { repository.settings.first() }
        val piper = PiperSpeaker(this)
        plainSpeaker = piper
        speaker = SwitchedSpeaker(piper) { settings.speech }
        feedback = DeviceFeedback(this) { settings }
        screenReader = ScreenReaderMonitor(this)
        voice = InterfaceVoice(speaker, { screenReader.active.value }, announcer)
        helpVoice = InterfaceVoice(piper, { screenReader.active.value }, announcer)
        val audio = getSystemService(AudioManager::class.java)
        keys = HardwareKeys(speaker, { settings }) { direction ->
            val adjust = if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjust, AudioManager.FLAG_SHOW_UI)
        }
        apply(saved)
    }

    /** Applies [s] at once (so the next words are already at the new speed) and saves it. */
    fun updateSettings(s: VoiceSettings) {
        apply(s)
        scope.launch { repository.save(s) }
    }

    private fun apply(s: VoiceSettings) {
        _settings.value = s
        speaker.rate = s.speechRate
    }
}
