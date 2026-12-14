package dev.readaloud.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.Feedback
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.voiceTarget

/**
 * Camera reader: the preview fills most of the screen and is one big "Read" control; the light
 * and Back are along the bottom.
 */
@Composable
fun ReaderScreen(onBack: () -> Unit) {
    val speaker = LocalSpeaker.current
    val feedback = LocalFeedback.current
    var camera by remember { mutableStateOf<CameraHandle?>(null) }
    var light by remember { mutableStateOf(false) }

    CameraPermissionGate(onBack = onBack) {
        VoiceScreen(
            title = "Reader",
            hint = "Hold the phone flat, about a foot above the text, and tap anywhere above the bottom buttons.",
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                Modifier.fillMaxSize().padding(Dimens.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.gap)
            ) {
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(shape)
                        .border(Dimens.border, Palette.YELLOW.toColor(), shape)
                        .voiceTarget(
                            label = "Read",
                            hint = "Takes a picture and reads the text in it out loud.",
                            onActivate = {
                                // T8 replaces this with capture, OCR and reading.
                                feedback.earcon(Feedback.Earcon.CAPTURED)
                                speaker.speak("Picture taken.")
                            }
                        )
                ) {
                    CameraPreview(
                        onReady = { camera = it },
                        onError = { speaker.speak("The camera could not start.") }
                    )
                    Text(
                        "Tap to read",
                        style = MaterialTheme.typography.titleLarge,
                        color = Palette.YELLOW.toColor(),
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                // Solid black behind the label: the camera image can be any color.
                                .background(Palette.BLACK.toColor())
                                .padding(vertical = 12.dp)
                    )
                }
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(Dimens.gap)) {
                    VoiceButton(
                        label = if (light) "Light on" else "Light off",
                        hint = "Turns the phone's flashlight on or off, for dim places.",
                        onActivate = {
                            val c = camera
                            if (c == null || !c.hasTorch) {
                                speaker.speak("This phone has no light.")
                            } else {
                                light = !light
                                c.torch(light)
                                speaker.speak(if (light) "Light on" else "Light off")
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxSize()
                    )
                    VoiceButton(
                        label = "Back",
                        hint = "Goes back to the main screen.",
                        onActivate = onBack,
                        modifier = Modifier.weight(1f).fillMaxSize()
                    )
                }
            }
        }
    }
}
