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
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen

/** What the screen says when it opens, for each activation mode. */
fun homeHint(mode: ActivationMode) = when (mode) {
    ActivationMode.TAP ->
        "Five buttons, top to bottom: Read text, Magnifier, Read a photo, Settings, Help. " +
            "Tap a button to use it. Rest your finger on a button to hear it, and keep it there for help."

    ActivationMode.DOUBLE_TAP ->
        "Five buttons, top to bottom: Read text, Magnifier, Read a photo, Settings, Help. " +
            "Touch a button to hear it, then double tap anywhere to use it."
}

/**
 * Five big buttons filling the screen. "Read text" is the largest and on top, where a thumb
 * lands first.
 */
@Composable
fun HomeScreen(
    onReadText: () -> Unit,
    onMagnifier: () -> Unit,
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
                label = "Magnifier",
                hint = "Shows what the camera sees, larger and with stronger colors if you like.",
                onActivate = onMagnifier,
                modifier = Modifier.fillMaxWidth().weight(1f)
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
        "and swipe left or right to go back or forward one sentence. Volume down pauses and volume up repeats the " +
        "sentence; hold a volume key to change the volume. A headset button pauses and plays. " +
        "To hear text without tapping, choose Settings, Camera, and set Camera reads to Live. " +
        "On a medicine label I say the medicine and the directions first. Always check with your pharmacist " +
        "if something sounds wrong. " +
        "The Magnifier shows what the camera sees, larger. Its Find button puts a box around a word you type. " +
        "The Voice button, near the bottom of the reading screen, turns my voice off and on. " +
        "Point the camera at a barcode to hear what the product is. For that, the barcode number is sent to " +
        "Open Food Facts, a public product list on the internet. To turn it off, choose Settings, Camera, Notice. " +
        "I also say best by and use by dates. " +
        "After reading a page, choose Next page to add another, or More to copy the text. " +
        "To copy just one sentence, hold your finger on it. " +
        "To hear the text in another app, choose Read a photo, then Other apps. " +
        "To hear only some of it, select it first. Without that button, choose Speak in the menu that Android shows. " +
        "To pause or stop it, use a headset button, or the player in Android's notifications. " +
        "To find a word, like a gate number, choose Read text, then Find. " +
        "Everything else stays on your phone."
