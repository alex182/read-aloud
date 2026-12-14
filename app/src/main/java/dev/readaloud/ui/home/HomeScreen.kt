package dev.readaloud.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.voice.ActivationMode
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen

/** What the screen says when it opens, for each activation mode. */
fun homeHint(mode: ActivationMode) = when (mode) {
    ActivationMode.TAP ->
        "Four buttons, top to bottom: Read text, Read a photo, Settings, Help. " +
            "Tap a button to use it. Rest your finger on a button to hear it, and keep it there for help."

    ActivationMode.DOUBLE_TAP ->
        "Four buttons, top to bottom: Read text, Read a photo, Settings, Help. " +
            "Touch a button to hear it, then double tap anywhere to use it."
}

/**
 * Four big buttons filling the screen. "Read text" is the largest and on top, where a thumb
 * lands first.
 */
@Composable
fun HomeScreen(
    onReadText: () -> Unit,
    onReadPhoto: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode = LocalVoiceSettings.current.activationMode
    VoiceScreen(title = "Read Aloud", hint = homeHint(mode), modifier = modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Text(
                "Read Aloud",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            VoiceButton(
                label = "Read text",
                detail = "Point the camera at text",
                hint = "Opens the camera. Point it at a page, label or sign, then tap the screen to hear the text.",
                onActivate = onReadText,
                modifier = Modifier.fillMaxWidth().weight(2f)
            )
            VoiceButton(
                label = "Read a photo",
                hint = "Choose a picture or screenshot that is already on your phone, and hear its text.",
                onActivate = onReadPhoto,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            VoiceButton(
                label = "Settings",
                hint = "Change the speaking speed, the voice, how buttons work, and more.",
                onActivate = onSettings,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            VoiceButton(
                label = "Help",
                hint = "Hear how to use Read Aloud.",
                onActivate = onHelp,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }
    }
}

/** Spoken by the Help button until a full Help screen exists. */
const val HELP_TEXT =
    "Read Aloud reads printed text out loud. Choose Read text, hold your phone about a foot above the page, " +
        "and tap anywhere on the screen. While I am reading, swipe down to stop, swipe up to start again, " +
        "and swipe left or right to go back or forward one sentence. You can also press volume down to stop. " +
        "Everything stays on your phone: Read Aloud never uses the internet."

@Composable
fun rememberComingSoon(): (String) -> Unit {
    val speaker = LocalSpeaker.current
    return { name -> speaker.speak("$name is not ready yet.") }
}
