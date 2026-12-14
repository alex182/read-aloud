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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** A picture or PDF shared with the app or opened with it. */
    private val incoming = MutableStateFlow<Uri?>(null)
    private lateinit var headset: HeadsetSession

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming.value = fileFrom(intent)
    }

    private fun fileFrom(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        Intent.ACTION_VIEW -> intent.data
        else -> null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ReadAloudApp
        if (savedInstanceState == null) incoming.value = fileFrom(intent)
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

    override fun onStop() {
        super.onStop()
        // Never keep talking from the background.
        (application as ReadAloudApp).speaker.stop()
    }
}
