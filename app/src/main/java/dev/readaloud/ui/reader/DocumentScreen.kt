package dev.readaloud.ui.reader

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.document.DocumentLoader
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.OcrResult
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.VoiceSettings
import dev.readaloud.ui.voice.voiceTarget

/**
 * Reads a file: a picture or a PDF, from "Read a photo", a share, or "Open with". Starts reading
 * as soon as it opens; [intro] is said first ("Reading the screenshot from 5 minutes ago").
 */
@Composable
fun DocumentScreen(
    uri: Uri,
    intro: String?,
    ocr: OcrEngine,
    onSettings: (VoiceSettings) -> Unit,
    onChooseAnother: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    ReadingScreen(uri, intro, "No text found in this file.", ocr, onSettings, onBack, onChooseAnother) { progress ->
        DocumentLoader(context, ocr).load(uri, progress)
    }
}

/** Reads the picture [ReadScreenService][dev.readaloud.ReadScreenService] took of another app. */
@Composable
fun OtherAppScreen(
    picture: Bitmap,
    ocr: OcrEngine,
    onSettings: (VoiceSettings) -> Unit,
    /** Goes back to the other app. */
    onBack: () -> Unit
) = ReadingScreen(
    picture,
    "Reading the screen.",
    "No text found on the screen. Some apps, like banks, don't let it be read.",
    ocr,
    onSettings,
    onBack
) { ocr.recognize(picture).text }

/** Reads text that was selected in another app. */
@Composable
fun SelectionScreen(
    text: String,
    onSettings: (VoiceSettings) -> Unit,
    /** Goes back to the other app. */
    onBack: () -> Unit
) = ReadingScreen(text, null, "No text was selected.", NoPictures, onSettings, onBack) {
    // A line break is the end of a paragraph or list item here, not of a printed line.
    text.replace(Regex("""\s*\n\s*"""), "\n\n")
}

/** For text that needs no recognizing: no model is loaded, and none is offered. */
private object NoPictures : OcrEngine {
    override suspend fun recognize(bitmap: Bitmap): OcrResult = error("there is no picture")
}

/** Starts reading what [load] gives as soon as it opens, and again when [what] changes. */
@Composable
private fun ReadingScreen(
    what: Any,
    intro: String?,
    nothing: String,
    ocr: OcrEngine,
    onSettings: (VoiceSettings) -> Unit,
    onBack: () -> Unit,
    onChooseAnother: (() -> Unit)? = null,
    load: suspend (progress: (String) -> Unit) -> String
) {
    val controller = rememberReaderController(ocr)
    val ui by controller.ui.collectAsState()
    val start = { controller.readDocument(intro, nothing, load) }
    LaunchedEffect(what) { start() }

    var more by remember { mutableStateOf(false) }
    if (more && ui.phase == ReaderPhase.RESULT) {
        MoreScreens(controller, ocr, onHome = null, onClose = { more = false })
        return
    }
    VoiceScreen(
        title = "Document",
        hint = "",
        modifier = Modifier.fillMaxSize(),
        gestures = rememberReadingGestures(controller),
        announce = false
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            val shape = RoundedCornerShape(20.dp)
            val area =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(shape)
                    .border(Dimens.border, Palette.YELLOW.toColor(), shape)
            when (ui.phase) {
                ReaderPhase.RESULT -> ResultArea(controller, ui, area)

                ReaderPhase.WORKING ->
                    Box(area, contentAlignment = Alignment.Center) {
                        Text(
                            ui.progress ?: "Reading…",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Palette.YELLOW.toColor(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }

                // Failed (the reason is spoken, or shown if the voice is off): offer to try again.
                ReaderPhase.AIMING ->
                    Box(
                        area.voiceTarget(label = "Try again", hint = "Reads it again.", onActivate = start),
                        contentAlignment = Alignment.Center
                    ) {
                        val problem = ui.problem?.takeIf { !LocalVoiceSettings.current.speech }
                        Text(
                            if (problem == null) "Try again" else "$problem Tap to try again.",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.headlineLarge,
                            color = Palette.YELLOW.toColor()
                        )
                    }
            }
            SwitchRow(
                controller,
                ocr,
                onSettings,
                onMore = {
                    controller.hush()
                    more = true
                }.takeIf { ui.phase == ReaderPhase.RESULT }
            )
            ButtonRow {
                if (onChooseAnother != null) {
                    VoiceButton(
                        label = "Another",
                        hint = "Choose another picture or file to read.",
                        onActivate = onChooseAnother,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                VoiceButton(
                    label = "Back",
                    hint = if (onChooseAnother == null) "Goes back to the app you were in." else "Goes back.",
                    onActivate = onBack,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}
