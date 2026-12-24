package dev.readaloud.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.SwappableOcr
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.ReadingColors
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.voiceTarget

/** Everything else that can be done with the text on screen: copy it, or read it with the other model. */
@Composable
fun MoreScreens(
    controller: ReaderController,
    ocr: OcrEngine?,
    /** Leaves reading; null if the reading screen has its own Back button. */
    onHome: (() -> Unit)?,
    onClose: () -> Unit
) {
    var copying by remember { mutableStateOf(false) }
    BackHandler { if (copying) copying = false else onClose() }
    if (copying) {
        CopyScreen(controller.lines, onBack = { copying = false })
        return
    }
    val swappable = ocr as? SwappableOcr
    val other = swappable?.model?.collectAsState()?.value?.let { m -> OcrModel.entries.first { it != m } }
    val names =
        listOfNotNull("Copy", other?.let { "Use ${it.title}" }, onHome?.let { "Main screen" }, "Back to text")
    VoiceScreen(
        title = "More",
        hint = "Buttons, top to bottom: ${names.joinToString(", ")}.",
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Heading("More")
            val each = Modifier.fillMaxWidth().weight(1f)
            VoiceButton("Copy", { copying = true }, each, hint = "Copies all of the text, or one line of it.")
            if (swappable != null && other != null) {
                VoiceButton(
                    "Use ${other.title}",
                    {
                        onClose()
                        swappable.use(other)
                        controller.modelChanged(other.title)
                    },
                    each,
                    hint = "Reads the same picture again with ${other.title}, the other way of turning it into text. " +
                        "Choose the usual one in Settings, Camera."
                )
            }
            if (onHome != null) {
                VoiceButton("Main screen", onHome, each, hint = "Stops reading and goes back to the main screen.")
            }
            VoiceButton("Back to text", onClose, each, hint = "Goes back to the text.")
        }
    }
}

/** The text line by line as printed: a tap copies a line. A button copies all of it. */
@Composable
fun CopyScreen(lines: List<String>, onBack: () -> Unit) {
    val context = LocalContext.current
    val speaker = LocalSpeaker.current
    val settings = LocalVoiceSettings.current
    var copied by remember { mutableStateOf<Int?>(null) }

    fun copy(index: Int) {
        val text = if (index == ALL) lines.joinToString("\n") else lines[index]
        context.copy(text)
        copied = index
        speaker.speak(if (index == ALL) "Copied all of the text." else "Copied line ${index + 1}.")
    }
    VoiceScreen(
        title = "Copy",
        hint = "Tap a line to copy it. Slide your finger over the lines to hear them. " +
            "Above them: Copy all, and Back.",
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Heading(
                when (val c = copied) {
                    null -> "Tap a line to copy"
                    ALL -> "Copied all"
                    else -> "Copied line ${c + 1}"
                },
                // Said by the app's voice already, unless it is off.
                live = !settings.speech
            )
            // Above the lines: Android shows what was copied over the bottom of the screen.
            ButtonRow {
                VoiceButton(
                    "Copy all",
                    { copy(ALL) },
                    Modifier.weight(1f).fillMaxHeight(),
                    hint = "Copies all of the text, to paste in another app."
                )
                VoiceButton("Back", onBack, Modifier.weight(1f).fillMaxHeight(), hint = "Goes back.")
            }
            val base = MaterialTheme.typography.bodyLarge
            val style =
                base.copy(
                    fontSize = base.fontSize * settings.textScale,
                    lineHeight =
                        base.lineHeight * settings.textScale
                )
            val plain = if (settings.readingColors == ReadingColors.YELLOW_ON_BLACK) Palette.YELLOW else Palette.WHITE
            val shape = RoundedCornerShape(20.dp)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(shape)
                        .border(Dimens.border, Palette.YELLOW.toColor(), shape)
                        .padding(12.dp)
            ) {
                itemsIndexed(lines) { i, line ->
                    val on = copied == i || copied == ALL
                    Text(
                        line,
                        style = style,
                        color = (if (on) Palette.HIGHLIGHT_FG else plain).toColor(),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = Dimens.minTarget)
                                .voiceTarget(
                                    label = line,
                                    hint = "Tap to copy this line.",
                                    onHold = {
                                        copy(i)
                                        true
                                    },
                                    onActivate = { copy(i) }
                                )
                                .background(
                                    (if (on) Palette.HIGHLIGHT_BG else Palette.SURFACE).toColor(),
                                    RoundedCornerShape(8.dp)
                                ).padding(12.dp)
                    )
                }
            }
        }
    }
}

/** Puts [text] on the clipboard. Android itself shows that it did. */
internal fun Context.copy(text: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Read Aloud", text))

@Composable
private fun Heading(text: String, live: Boolean = false) = Text(
    text,
    style = MaterialTheme.typography.headlineLarge,
    color = MaterialTheme.colorScheme.primary,
    modifier =
        Modifier.semantics {
            heading()
            if (live) liveRegion = LiveRegionMode.Polite
        }
)

private const val ALL = -1
