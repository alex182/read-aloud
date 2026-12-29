package dev.readaloud.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.SwappableOcr
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.ReadingColors
import dev.readaloud.ui.voice.ScreenGestures
import dev.readaloud.ui.voice.Swipe
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceSettings
import dev.readaloud.ui.voice.voiceTarget

/** Swipes and two-finger tap that control reading, active only while there is a result. */
@Composable
fun rememberReadingGestures(controller: ReaderController): ScreenGestures = remember(controller) {
    ScreenGestures(
        onSwipe = { dir ->
            if (controller.ui.value.phase != ReaderPhase.RESULT) {
                false
            } else {
                when (dir) {
                    Swipe.LEFT -> controller.previous()
                    Swipe.RIGHT -> controller.next()
                    Swipe.DOWN -> controller.stop()
                    Swipe.UP -> controller.restart()
                }
                true
            }
        },
        onTwoFingerTap = { controller.togglePause() }
    )
}

/**
 * The voice on/off button, and beside it Find while aiming ([onFind] given), More with text on
 * screen ([onMore] given), or else, if [ocr] has more than one model, a button to swap them.
 */
@Composable
fun SwitchRow(
    controller: ReaderController,
    ocr: OcrEngine?,
    onSettings: (VoiceSettings) -> Unit,
    onFind: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Dimens.gap)
    ) {
        val each = Modifier.weight(1f).fillMaxHeight()
        VoiceSwitch(controller, onSettings, each)
        if (onFind != null) {
            VoiceButton(
                label = "Find",
                hint = "Looks for a word or number you type, like a gate or a room, and says where it is.",
                onActivate = onFind,
                modifier = each
            )
        } else if (onMore != null) {
            VoiceButton(
                label = "More",
                hint = if (ocr is SwappableOcr) {
                    "Copy the text, or read the picture again another way."
                } else {
                    "Copy the text."
                },
                onActivate = onMore,
                modifier = each
            )
        } else if (ocr is SwappableOcr) {
            ModelSwitch(controller, ocr, each)
        }
    }
}

/** Swaps the OCR model for this visit, and reads the same picture again with it if there is one. */
@Composable
private fun ModelSwitch(controller: ReaderController, ocr: SwappableOcr, modifier: Modifier) {
    val model by ocr.model.collectAsState()
    val other = OcrModel.entries.first { it != model }
    VoiceButton(
        label = model.title,
        hint = "I am using ${model.title} to turn the picture into text. Tap to use ${other.title}. " +
            "If there is text on screen, I read the same picture again. Choose the usual one in Settings, Camera.",
        onActivate = {
            ocr.use(other)
            controller.modelChanged(other.title)
        },
        modifier = modifier
    )
}

/** Turns the app's voice on and off without leaving the text. */
@Composable
private fun VoiceSwitch(controller: ReaderController, onSettings: (VoiceSettings) -> Unit, modifier: Modifier) {
    val settings = LocalVoiceSettings.current
    VoiceButton(
        label = if (settings.speech) "Voice on" else "Voice off",
        hint = "Turns my voice on or off. When off, the text is shown but not read aloud.",
        onActivate = {
            val on = !settings.speech
            controller.switchVoice(on) { onSettings(settings.copy(speech = on)) }
        },
        modifier = modifier
    )
}

/** The text being read, as one big control: tap to pause, resume, or read again. */
@Composable
fun ResultArea(controller: ReaderController, ui: ReaderUi, modifier: Modifier = Modifier) {
    val settings = LocalVoiceSettings.current
    val context = LocalContext.current
    val speaker = LocalSpeaker.current
    val list = rememberLazyListState()
    var top by remember { mutableFloatStateOf(0f) }

    fun copy(sentence: String) {
        controller.hush()
        context.copy(sentence)
        speaker.speak("Copied: $sentence")
    }
    val keys = if (settings.volumeKeys) " Volume down pauses, volume up repeats the sentence." else ""
    Box(
        modifier.voiceTarget(
            label =
                when {
                    !settings.speech -> "Text, voice is off"
                    ui.speaking -> "Pause"
                    ui.finished -> "Read again"
                    else -> "Resume"
                },
            hint =
                "Tap to pause or resume. Swipe right for the next sentence, left for the previous one. " +
                    "Swipe down to stop, up to start again. Hold a finger on some text to copy it." + keys,
            actions = listOf(
                "Next sentence" to { controller.next() },
                "Previous sentence" to { controller.previous() },
                "Repeat sentence" to { controller.repeat() },
                "Start again" to { controller.restart() },
                "Stop" to { controller.stop() },
                "Copy sentence" to { ui.sentences.getOrNull(ui.current)?.let(::copy) }
            ),
            onHold = { at ->
                val y = at.y - top
                val held = list.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                held?.let { ui.sentences.getOrNull(it.index) }?.let(::copy) != null
            },
            onActivate = { controller.togglePause() }
        )
    ) { SentenceList(ui, list, onTop = { top = it }) }
}

/** The recognized text, large, with the sentence being read highlighted and kept in view. */
@Composable
private fun SentenceList(ui: ReaderUi, list: LazyListState, onTop: (Float) -> Unit) {
    val settings = LocalVoiceSettings.current
    val base = MaterialTheme.typography.bodyLarge
    val style = base.copy(
        fontSize = base.fontSize * settings.textScale,
        lineHeight =
            base.lineHeight * settings.textScale
    )
    val yellow = settings.readingColors == ReadingColors.YELLOW_ON_BLACK
    // Yellow text gets a white highlight; white text a yellow one. Both are black-on-light, 7:1+.
    val textColor = if (yellow) Palette.YELLOW else Palette.WHITE
    val highlight = if (yellow) Palette.WHITE else Palette.HIGHLIGHT_BG
    LaunchedEffect(ui.current) { if (ui.current in ui.sentences.indices) list.animateScrollToItem(ui.current) }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().padding(16.dp).onGloballyPositioned { onTop(it.positionInRoot().y) }
    ) {
        itemsIndexed(ui.sentences) { i, s ->
            val on = i == ui.current
            Text(
                s,
                style = style,
                color = (if (on) Palette.HIGHLIGHT_FG else textColor).toColor(),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(
                            (if (on) highlight else Palette.BLACK).toColor(),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp)
            )
        }
    }
}
