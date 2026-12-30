package dev.readaloud

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.readaloud.camera.ImageSource
import dev.readaloud.controls.HeadsetSession
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.AnnouncementRegion
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalHardwareKeys
import dev.readaloud.ui.voice.LocalReadingSpeaker
import dev.readaloud.ui.voice.LocalScreenReader
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** What the app was asked to do when it was opened from somewhere other than its icon. */
sealed interface Incoming {
    /** Read a picture or PDF, shared with the app or opened with it. */
    data class File(val uri: Uri) : Incoming

    /** Open the camera: from the home screen shortcut or the Quick Settings tile. */
    data object Camera : Incoming

    /** Read the picture of another app's screen, from [ReadScreenService]. */
    data object Screen : Incoming
}

class MainActivity : ComponentActivity() {
    private val incoming = MutableStateFlow<Incoming?>(null)
    private lateinit var headset: HeadsetSession

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = request(intent)
    }

    private fun request(intent: Intent?): Incoming? = when (intent?.action) {
        Intent.ACTION_SEND ->
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(Incoming::File)

        Intent.ACTION_VIEW -> intent.data?.let(Incoming::File)

        ACTION_READ_TEXT -> Incoming.Camera

        ACTION_READ_SCREEN -> Incoming.Screen.takeIf { (application as ReadAloudApp).screenPicture != null }

        else -> null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ReadAloudApp
        if (savedInstanceState == null) incoming.value = request(intent)
        // Volume keys change the speech volume, not the ringer, whether or not anything is playing.
        volumeControlStream = AudioManager.STREAM_MUSIC
        headset = HeadsetSession(this, app.keys)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    combine(app.speaker.state, app.settingsFlow) { speech, settings ->
                        Triple(settings.headsetButton, speech.speaking, app.keys.controls?.reading == true)
                    }.collect { (enabled, speaking, reading) -> headset.update(enabled, speaking, reading) }
                } finally {
                    headset.deactivate()
                }
            }
        }
        if (BuildConfig.DEBUG) {
            // Emulator testing: am start ... --es test_image /path/in/app/external/files.png
            intent.getStringExtra("test_image")?.let { path ->
                app.imageOverride = ImageSource { BitmapFactory.decodeFile(path) ?: error("cannot read $path") }
            }
        }
        setContent {
            val settings by app.settingsFlow.collectAsState()
            val screenReader by app.screenReader.active.collectAsState()
            CompositionLocalProvider(
                LocalSpeaker provides app.voice,
                LocalReadingSpeaker provides app.speaker,
                LocalScreenReader provides screenReader,
                LocalFeedback provides app.feedback,
                LocalVoiceSettings provides settings,
                LocalHardwareKeys provides app.keys
            ) {
                ReadAloudTheme {
                    // Surface sets LocalContentColor to onBackground (white); without it text defaults to black.
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.safeDrawingPadding()) {
                            AppNavigation(app, incoming) { incoming.value = null }
                            // Last in reading order, so TalkBack never starts on it.
                            AnnouncementRegion(app.announcer, Modifier.align(Alignment.BottomEnd))
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keys = (application as ReadAloudApp).keys
        return keys.onKey(event.keyCode, event.action, event.repeatCount) || super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
        headset.release()
    }

    override fun onStart() {
        super.onStart()
        // The app itself is about to speak.
        SelectionService.end()
        _inFront.value = true
    }

    override fun onStop() {
        super.onStop()
        _inFront.value = false
        // Never keep talking from the background. (SelectionService does, with its own controls.)
        (application as ReadAloudApp).speaker.stop()
    }

    companion object {
        private val _inFront = MutableStateFlow(false)

        /** Whether the app itself is on the screen. */
        val inFront: StateFlow<Boolean> = _inFront.asStateFlow()

        /** Also written out in res/xml/shortcuts.xml. */
        const val ACTION_READ_TEXT = "dev.readaloud.READ_TEXT"
        const val ACTION_READ_SCREEN = "dev.readaloud.READ_SCREEN"
    }
}
