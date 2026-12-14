package dev.readaloud

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dev.readaloud.ui.home.HELP_TEXT
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.home.rememberComingSoon
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ReadAloudApp
        setContent {
            CompositionLocalProvider(
                LocalSpeaker provides app.speaker,
                LocalFeedback provides app.feedback,
                LocalVoiceSettings provides app.settings
            ) {
                ReadAloudTheme {
                    // Surface sets LocalContentColor to onBackground (white); without it text defaults to black.
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.safeDrawingPadding()) {
                            val comingSoon = rememberComingSoon()
                            HomeScreen(
                                onReadText = { comingSoon("Read text") },
                                onReadPhoto = { comingSoon("Read a photo") },
                                onSettings = { comingSoon("Settings") },
                                onHelp = { app.speaker.speak(HELP_TEXT) }
                            )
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
