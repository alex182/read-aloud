package dev.readaloud

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.theme.ReadAloudTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReadAloudTheme {
                // Surface sets LocalContentColor to onBackground (white); without it text defaults to black.
                LaunchedEffect(Unit) {
                    // Placeholder greeting until T5's ScreenAnnouncer.
                    (application as ReadAloudApp).speaker.speak(
                        "Read Aloud. Point the camera at text and I will read it to you."
                    )
                }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        HomeScreen()
                    }
                }
            }
        }
    }
}
