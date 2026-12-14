package dev.readaloud

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.ui.Modifier
import dev.readaloud.camera.ImageSource
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** A picture or PDF shared with the app or opened with it. */
    private val incoming = MutableStateFlow<Uri?>(null)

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
        if (BuildConfig.DEBUG) {
            // Emulator testing: am start ... --es test_image /path/in/app/external/files.png
            intent.getStringExtra("test_image")?.let { path ->
                app.imageOverride = ImageSource { BitmapFactory.decodeFile(path) ?: error("cannot read $path") }
            }
        }
        setContent {
            val settings by app.settingsFlow.collectAsState()
            CompositionLocalProvider(
                LocalSpeaker provides app.speaker,
                LocalFeedback provides app.feedback,
                LocalVoiceSettings provides settings
            ) {
                ReadAloudTheme {
                    // Surface sets LocalContentColor to onBackground (white); without it text defaults to black.
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.safeDrawingPadding()) {
                            AppNavigation(app, incoming) { incoming.value = null }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Never keep talking from the background.
        (application as ReadAloudApp).speaker.stop()
    }
}
